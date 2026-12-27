// Formes renvoyées par l'API Leavora (voir backend/README.md).

DateTime _date(Object? value) => DateTime.parse(value! as String);

double _number(Object? value) => (value! as num).toDouble();

enum RequestStatus {
  draft('BROUILLON', 'Brouillon'),
  pending('EN_ATTENTE', 'En attente'),
  approved('APPROUVEE', 'Acceptée'),
  rejected('REFUSEE', 'Refusée'),
  cancelled('ANNULEE', 'Annulée');

  const RequestStatus(this.code, this.label);
  final String code;
  final String label;

  static RequestStatus parse(String code) =>
      values.firstWhere((s) => s.code == code);
}

class LeaveRequest {
  LeaveRequest.fromJson(Map<String, dynamic> json)
    : id = json['id'] as String,
      type = json['type'] as String,
      start = _date(json['startDate']),
      end = _date(json['endDate']),
      startHalfDay = json['startHalfDay'] as bool,
      endHalfDay = json['endHalfDay'] as bool,
      days = _number(json['days']),
      reason = json['reason'] as String?,
      status = RequestStatus.parse(json['status'] as String);

  final String id;
  final String type;
  final DateTime start;
  final DateTime end;
  final bool startHalfDay;
  final bool endHalfDay;
  final double days;
  final String? reason;
  final RequestStatus status;

  /// Mêmes règles que le serveur : en attente, ou approuvé et pas commencé.
  bool cancellableOn(DateTime today) =>
      status == RequestStatus.pending ||
      (status == RequestStatus.approved && start.isAfter(today));
}

class Balance {
  Balance.fromJson(Map<String, dynamic> json)
    : type = json['type'] as String,
      year = json['year'] as int,
      acquired = _number(json['acquired']),
      taken = _number(json['taken']),
      pending = _number(json['pending']),
      available = _number(json['available']);

  final String type;
  final int year;
  final double acquired;
  final double taken;
  final double pending;
  final double available;

  /// Acquis, reports et ajustements compris.
  double get total => available + taken + pending;
}

class LeaveType {
  LeaveType.fromJson(Map<String, dynamic> json)
    : id = json['id'] as String,
      code = json['code'] as String,
      name = json['name'] as String;

  final String id;
  final String code;
  final String name;
}

class PendingApproval {
  PendingApproval.fromJson(Map<String, dynamic> json)
    : approvalId = json['approvalId'] as String,
      requestId = json['requestId'] as String,
      employee = json['employee'] as String,
      type = json['type'] as String,
      start = _date(json['startDate']),
      end = _date(json['endDate']),
      days = _number(json['days']),
      reason = json['reason'] as String?,
      step = json['step'] as int;

  final String approvalId;
  final String requestId;
  final String employee;
  final String type;
  final DateTime start;
  final DateTime end;
  final double days;
  final String? reason;
  final int step;
}

class AppNotification {
  AppNotification.fromJson(Map<String, dynamic> json)
    : id = json['id'] as String,
      type = json['type'] as String,
      requestId = json['requestId'] as String?,
      createdAt = _date(json['createdAt']).toLocal();

  final String id;
  final String type;
  final String? requestId;
  final DateTime createdAt;
}
