import 'package:flutter/material.dart';

import '../api/models.dart';
import '../format.dart';
import '../session.dart';
import '../theme.dart';
import '../widgets.dart';
import 'detail.dart';

/// Congés personnels du mois. Les jours fériés et les absences de l'équipe
/// ne sont pas encore exposés par l'API.
class CalendarScreen extends StatefulWidget {
  const CalendarScreen({super.key});

  @override
  State<CalendarScreen> createState() => _CalendarScreenState();
}

class _CalendarScreenState extends State<CalendarScreen> {
  DateTime _month = DateTime(DateTime.now().year, DateTime.now().month);

  void _move(int months) =>
      setState(() => _month = DateTime(_month.year, _month.month + months));

  @override
  Widget build(BuildContext context) => RefreshIndicator(
    onRefresh: () async => SessionScope.of(context).changed(),
    child: ListView(
      padding: const EdgeInsets.fromLTRB(20, 16, 20, 32),
      children: [
        const Header('Calendrier'),
        const SizedBox(height: 16),
        Loader<List<LeaveRequest>>(
          load: (api) => api.requests(),
          builder: (context, all) => _content(
            all
                .where(
                  (r) =>
                      r.status == RequestStatus.pending ||
                      r.status == RequestStatus.approved,
                )
                .toList(),
          ),
        ),
      ],
    ),
  );

  Widget _content(List<LeaveRequest> active) {
    final last = DateTime(_month.year, _month.month + 1, 0);
    final inMonth =
        active
            .where((r) => !r.end.isBefore(_month) && !r.start.isAfter(last))
            .toList()
          ..sort((a, b) => a.start.compareTo(b.start));
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Panel(
          child: Column(
            children: [
              Row(
                children: [
                  CircleButton(
                    Icons.chevron_left,
                    label: 'Mois précédent',
                    onTap: () => _move(-1),
                  ),
                  Expanded(
                    child: Text(
                      monthTitle(_month),
                      textAlign: TextAlign.center,
                      style: ts(16, w8),
                    ),
                  ),
                  CircleButton(
                    Icons.chevron_right,
                    label: 'Mois suivant',
                    onTap: () => _move(1),
                  ),
                ],
              ),
              const SizedBox(height: 8),
              GridView.count(
                crossAxisCount: 7,
                shrinkWrap: true,
                physics: const NeverScrollableScrollPhysics(),
                mainAxisSpacing: 4,
                crossAxisSpacing: 4,
                children: [
                  for (final d in const ['L', 'M', 'M', 'J', 'V', 'S', 'D'])
                    Center(child: Text(d, style: ts(11, w8, C.muted))),
                  for (var i = 1; i < _month.weekday; i++) const SizedBox(),
                  for (var day = 1; day <= last.day; day++)
                    _day(DateTime(_month.year, _month.month, day), inMonth),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 10),
        Wrap(
          spacing: 14,
          children: [
            _legend(C.amberBg, 'En attente'),
            _legend(C.greenBg, 'Acceptée'),
            _legend(C.grey, 'Week-end'),
          ],
        ),
        const SizedBox(height: 14),
        Text('Mes congés ce mois', style: ts(16, w8)),
        const SizedBox(height: 10),
        if (inMonth.isEmpty)
          const Empty('Aucun congé ce mois-ci.')
        else
          PanelList(
            children: [
              for (final r in inMonth)
                ListTile(
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute(
                      builder: (_) => DetailScreen(requestId: r.id),
                    ),
                  ),
                  title: Text(r.type, style: ts(13, w8)),
                  subtitle: Text(
                    period(r.start, r.end),
                    style: ts(12, FontWeight.w600, C.muted),
                  ),
                  trailing: StatusChip(r.status),
                ),
            ],
          ),
      ],
    );
  }

  Widget _day(DateTime date, List<LeaveRequest> requests) {
    final leave = requests
        .where((r) => !date.isBefore(r.start) && !date.isAfter(r.end))
        .firstOrNull;
    final weekend = date.weekday >= DateTime.saturday;
    final (background, color) = weekend
        ? (C.grey, C.muted)
        : switch (leave?.status) {
            RequestStatus.pending => (C.amberBg, C.amber),
            RequestStatus.approved => (C.greenBg, C.green),
            _ => (Colors.transparent, C.navy),
          };
    return Container(
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(10),
        border: date == dateOnly(DateTime.now())
            ? Border.all(color: C.navy, width: 1.5)
            : null,
      ),
      child: Text('${date.day}', style: ts(12, w8, color)),
    );
  }

  Widget _legend(Color color, String label) => Row(
    mainAxisSize: MainAxisSize.min,
    children: [
      Container(
        width: 14,
        height: 14,
        decoration: BoxDecoration(
          color: color,
          border: Border.all(color: C.line),
          borderRadius: BorderRadius.circular(4),
        ),
      ),
      const SizedBox(width: 5),
      Text(label, style: ts(11, w7, C.muted)),
    ],
  );
}
