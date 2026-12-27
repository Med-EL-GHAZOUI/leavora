import 'package:flutter/material.dart';

import '../api/models.dart';
import '../format.dart';
import '../theme.dart';
import '../widgets.dart';

/// Le solde mis en avant : le congé annuel de l'année, sinon le premier.
Balance? mainBalance(List<Balance> balances, int year) {
  if (balances.isEmpty) return null;
  final current = balances.where((b) => b.year == year).toList();
  final pool = current.isEmpty ? balances : current;
  return pool.firstWhere(
    (b) => b.type.toLowerCase().contains('annuel'),
    orElse: () => pool.first,
  );
}

class SegmentBar extends StatelessWidget {
  const SegmentBar({super.key, required this.total, required this.parts});
  final double total;
  final List<(double, Color)> parts;

  @override
  Widget build(BuildContext context) => ClipRRect(
    borderRadius: BorderRadius.circular(9),
    child: Container(
      height: 8,
      color: C.track,
      child: LayoutBuilder(
        builder: (context, box) => Row(
          children: [
            for (final (value, color) in parts)
              if (total > 0 && value > 0)
                Container(
                  width: box.maxWidth * (value / total).clamp(0, 1),
                  margin: const EdgeInsets.only(right: 2),
                  color: color,
                ),
          ],
        ),
      ),
    ),
  );
}

class BalancesScreen extends StatelessWidget {
  const BalancesScreen({super.key});

  @override
  Widget build(BuildContext context) => ScreenPage(
    title: 'Mes soldes',
    children: [
      Loader<(List<Balance>, List<LeaveRequest>)>(
        load: (api) => (api.balances(), api.requests()).wait,
        builder: (context, data) => _content(data.$1, data.$2),
      ),
    ],
  );

  Widget _content(List<Balance> balances, List<LeaveRequest> requests) {
    if (balances.isEmpty) {
      return const Empty('Aucun solde ouvert pour le moment.');
    }
    final main = mainBalance(balances, DateTime.now().year)!;
    // Reconstitué à partir du solde et des demandes en cours.
    final moves = <(String, String, double, Color)>[
      for (final r in requests)
        if (r.type == main.type && r.start.year == main.year)
          if (r.status == RequestStatus.pending)
            (
              'Réservation',
              'Demande du ${period(r.start, r.end)}',
              -r.days,
              C.amber,
            )
          else if (r.status == RequestStatus.approved)
            ('Débit', 'Congé du ${period(r.start, r.end)}', -r.days, C.navy),
      ('Acquisition ${main.year}', main.type, main.acquired, C.green),
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final b in balances) ...[_card(b), const SizedBox(height: 12)],
        const SizedBox(height: 4),
        Text('Historique · ${main.type.toLowerCase()}', style: ts(16, w8)),
        const SizedBox(height: 10),
        PanelList(
          children: [
            for (final (title, subtitle, value, color) in moves)
              ListTile(
                title: Text(title, style: ts(13, w8)),
                subtitle: Text(
                  subtitle,
                  style: ts(12, FontWeight.w600, C.muted),
                ),
                trailing: Text(
                  '${value < 0 ? '−' : '+'} ${number(value.abs())}',
                  style: ts(14, w8, color),
                ),
              ),
          ],
        ),
      ],
    );
  }

  Widget _card(Balance b) => Panel(
    child: Column(
      children: [
        Row(
          children: [
            IconTile(typeIcon(b.type)),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('${b.type} ${b.year}', style: ts(14, w8)),
                  Text(
                    '${number(b.taken)} pris · ${number(b.pending)} en attente',
                    style: ts(12, FontWeight.w600, C.muted),
                  ),
                ],
              ),
            ),
            Text.rich(
              TextSpan(
                children: [
                  TextSpan(text: number(b.available), style: ts(22, w8)),
                  TextSpan(
                    text: ' / ${number(b.total)} j',
                    style: ts(12, w7, C.muted),
                  ),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: 10),
        SegmentBar(total: b.total, parts: [(b.available, C.blue)]),
      ],
    ),
  );
}
