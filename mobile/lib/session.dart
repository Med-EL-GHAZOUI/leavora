import 'dart:convert';

import 'package:flutter/widgets.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'api/api.dart';

abstract class TokenStore {
  Future<Map<String, String>?> read();
  Future<void> write(String token, String email);
  Future<void> clear();
}

class SecureTokenStore implements TokenStore {
  const SecureTokenStore();
  static const _storage = FlutterSecureStorage();

  @override
  Future<Map<String, String>?> read() async {
    final token = await _storage.read(key: 'token');
    final email = await _storage.read(key: 'email');
    if (token == null || email == null) return null;
    return {'token': token, 'email': email};
  }

  @override
  Future<void> write(String token, String email) async {
    await _storage.write(key: 'token', value: token);
    await _storage.write(key: 'email', value: email);
  }

  @override
  Future<void> clear() => _storage.deleteAll();
}

class Session extends ChangeNotifier {
  Session(this.api, this.store) {
    api.onUnauthorized = logout;
  }

  final Api api;
  final TokenStore store;

  /// Incrémenté après chaque écriture : les écrans rechargent leurs données.
  final revision = ValueNotifier<int>(0);

  String? _email;
  List<String> _roles = const [];

  bool get loggedIn => api.token != null;
  String get email => _email ?? '';
  List<String> get roles => _roles;
  bool get isValidator => _roles.contains('MANAGER') || _roles.contains('HR');

  /// L'API n'expose pas encore la fiche employé : le nom vient de l'e-mail.
  String get firstName => _words.isEmpty ? '' : _words.first;
  String get displayName => _words.join(' ');
  String get initials =>
      _words.take(2).map((w) => w.substring(0, 1)).join().toUpperCase();

  List<String> get _words => email
      .split('@')
      .first
      .split(RegExp(r'[._-]+'))
      .where((w) => w.isNotEmpty)
      .map((w) => w[0].toUpperCase() + w.substring(1))
      .toList();

  String get roleLabel {
    if (_roles.contains('HR')) return 'Ressources humaines';
    if (_roles.contains('MANAGER')) return 'Manager';
    if (_roles.contains('COMPANY_ADMIN')) return 'Administration';
    return 'Employé';
  }

  Future<void> restore() async {
    try {
      final saved = await store.read();
      if (saved == null) return;
      final claims = _claims(saved['token']!);
      final expires = DateTime.fromMillisecondsSinceEpoch(
        (claims['exp'] as int) * 1000,
      );
      if (expires.isBefore(DateTime.now())) return await store.clear();
      _open(saved['token']!, saved['email']!, claims);
    } catch (e) {
      debugPrint('Session illisible : $e');
    }
  }

  Future<void> login(String email, String password) async {
    final token = await api.login(email, password);
    _open(token, email, _claims(token));
    await store.write(token, email);
  }

  Future<void> logout() async {
    if (!loggedIn) return;
    api.token = null;
    _email = null;
    _roles = const [];
    notifyListeners();
    await store.clear();
  }

  void changed() => revision.value++;

  void _open(String token, String email, Map<String, dynamic> claims) {
    api.token = token;
    _email = email;
    _roles = List<String>.from(claims['roles'] as List? ?? const []);
    notifyListeners();
  }

  static Map<String, dynamic> _claims(String token) =>
      jsonDecode(
            utf8.decode(
              base64Url.decode(base64Url.normalize(token.split('.')[1])),
            ),
          )
          as Map<String, dynamic>;
}

class SessionScope extends InheritedWidget {
  const SessionScope({super.key, required this.session, required super.child});

  final Session session;

  static Session of(BuildContext context) =>
      context.getInheritedWidgetOfExactType<SessionScope>()!.session;

  @override
  bool updateShouldNotify(SessionScope oldWidget) =>
      session != oldWidget.session;
}
