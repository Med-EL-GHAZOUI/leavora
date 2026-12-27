import 'package:intl/intl.dart';

String _f(String pattern, DateTime date) =>
    DateFormat(pattern, 'fr_FR').format(date);

String longDate(DateTime d) => _f('d MMMM y', d);
String dayMonth(DateTime d) => _f('d MMMM', d);
String monthTitle(DateTime d) {
  final text = _f('MMMM y', d);
  return text[0].toUpperCase() + text.substring(1);
}

String shortMonth(DateTime d) => _f('MMM', d).replaceAll('.', '').toUpperCase();

String stamp(DateTime d) => _f("d MMMM, HH:mm", d);

/// « 18 au 24 août 2027 », « 2 mars 2027 ».
String period(DateTime start, DateTime end) {
  if (start == end) return longDate(start);
  if (start.year == end.year && start.month == end.month) {
    return '${start.day} au ${longDate(end)}';
  }
  if (start.year == end.year) return '${dayMonth(start)} au ${longDate(end)}';
  return '${longDate(start)} au ${longDate(end)}';
}

String number(double value) => value == value.roundToDouble()
    ? value.toStringAsFixed(0)
    : value.toStringAsFixed(1).replaceAll('.', ',');

String dayCount(double value) =>
    '${number(value)} jour${value >= 2 ? 's' : ''}';

DateTime dateOnly(DateTime d) => DateTime(d.year, d.month, d.day);
