import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import 'models.dart';

class ApiException implements Exception {
  ApiException(this.status, this.message);

  /// 0 quand le serveur n'a pas répondu.
  final int status;
  final String message;

  @override
  String toString() => message;
}

class Api {
  Api({required this.baseUrl, http.Client? client, this.onUnauthorized})
    : _client = client ?? http.Client();

  final String baseUrl;
  final http.Client _client;

  String? token;

  /// Appelé quand le jeton est refusé ou expiré.
  void Function()? onUnauthorized;

  Future<String> login(String email, String password) async {
    final json = await _send(
      'POST',
      '/auth/login',
      body: {'email': email, 'password': password},
    );
    return (json as Map<String, dynamic>)['accessToken'] as String;
  }

  Future<List<LeaveType>> leaveTypes() =>
      _list('/leave-types', LeaveType.fromJson);

  Future<List<Balance>> balances() =>
      _list('/leave-balances/me', Balance.fromJson);

  Future<List<LeaveRequest>> requests() =>
      _list('/leave-requests', LeaveRequest.fromJson);

  Future<LeaveRequest> request(String id) async => LeaveRequest.fromJson(
    await _send('GET', '/leave-requests/$id') as Map<String, dynamic>,
  );

  Future<double> preview({
    required String leaveTypeId,
    required DateTime start,
    required DateTime end,
    bool startHalfDay = false,
    bool endHalfDay = false,
  }) async {
    final json = await _send(
      'POST',
      '/leave-requests/preview',
      body: _period(leaveTypeId, start, end, startHalfDay, endHalfDay),
    );
    return ((json as Map<String, dynamic>)['days'] as num).toDouble();
  }

  Future<LeaveRequest> submit({
    required String leaveTypeId,
    required DateTime start,
    required DateTime end,
    bool startHalfDay = false,
    bool endHalfDay = false,
    String? reason,
  }) async {
    final json = await _send(
      'POST',
      '/leave-requests',
      body: {
        ..._period(leaveTypeId, start, end, startHalfDay, endHalfDay),
        'reason': reason,
      },
    );
    return LeaveRequest.fromJson(json as Map<String, dynamic>);
  }

  Future<void> cancel(String requestId) =>
      _send('POST', '/leave-requests/$requestId/cancel');

  Future<List<PendingApproval>> approvals() =>
      _list('/approvals', PendingApproval.fromJson);

  Future<void> approve(String approvalId) =>
      _send('POST', '/approvals/$approvalId/approve', body: {});

  Future<void> reject(String approvalId, String comment) => _send(
    'POST',
    '/approvals/$approvalId/reject',
    body: {'comment': comment},
  );

  Future<List<AppNotification>> notifications() =>
      _list('/notifications', AppNotification.fromJson);

  static String isoDate(DateTime date) =>
      '${date.year.toString().padLeft(4, '0')}-'
      '${date.month.toString().padLeft(2, '0')}-'
      '${date.day.toString().padLeft(2, '0')}';

  Map<String, Object> _period(
    String leaveTypeId,
    DateTime start,
    DateTime end,
    bool startHalfDay,
    bool endHalfDay,
  ) => {
    'leaveTypeId': leaveTypeId,
    'startDate': isoDate(start),
    'endDate': isoDate(end),
    'startHalfDay': startHalfDay,
    'endHalfDay': endHalfDay,
  };

  Future<List<T>> _list<T>(
    String path,
    T Function(Map<String, dynamic>) parse,
  ) async {
    final json = await _send('GET', path) as List<dynamic>;
    return [for (final item in json) parse(item as Map<String, dynamic>)];
  }

  Future<dynamic> _send(String method, String path, {Object? body}) async {
    final request = http.Request(method, Uri.parse('$baseUrl/api/v1$path'));
    request.headers['Accept'] = 'application/json';
    if (token != null) request.headers['Authorization'] = 'Bearer $token';
    if (body != null) {
      request.headers['Content-Type'] = 'application/json';
      request.body = jsonEncode(body);
    }

    final http.Response response;
    try {
      response = await http.Response.fromStream(
        await _client.send(request).timeout(const Duration(seconds: 15)),
      );
    } on TimeoutException {
      throw ApiException(0, 'Le serveur ne répond pas.');
    } on http.ClientException {
      throw ApiException(0, 'Impossible de joindre le serveur.');
    }

    final status = response.statusCode;
    if (status >= 200 && status < 300) {
      if (response.bodyBytes.isEmpty) return null;
      return jsonDecode(utf8.decode(response.bodyBytes));
    }
    final isLogin = path == '/auth/login';
    if (status == 401 && !isLogin) onUnauthorized?.call();
    throw ApiException(status, _message(response, isLogin));
  }

  String _message(http.Response response, bool isLogin) {
    try {
      final json = jsonDecode(utf8.decode(response.bodyBytes));
      final detail = json['detail'] ?? json['message'];
      if (detail is String && detail.isNotEmpty) return detail;
    } catch (_) {
      // réponse sans corps JSON : message selon le statut
    }
    return switch (response.statusCode) {
      400 => 'Données invalides.',
      401 =>
        isLogin
            ? 'E-mail ou mot de passe incorrect.'
            : 'Session expirée, reconnectez-vous.',
      403 => 'Action non autorisée.',
      404 => 'Élément introuvable.',
      409 => 'Conflit : la demande a changé ou la période est déjà prise.',
      422 => 'Le serveur a refusé : une règle de congé n’est pas respectée.',
      _ => 'Erreur du serveur (${response.statusCode}).',
    };
  }
}
