import 'package:flutter/material.dart';

import '../api/models.dart';
import '../format.dart';
import '../session.dart';
import '../theme.dart';
import '../widgets.dart';

class DetailScreen extends StatelessWidget {
  const DetailScreen({super.key, required this.requestId});
  final String requestId;

  @override
  Widget build(BuildContext context) => ScreenPage(
    title: 'Demande de congé',
    children: [
      Loader<LeaveRequest>(
        load: (api) => api.request(requestId),
        builder: _content,
      ),
    ],
  );

  Widget _content(BuildContext context, LeaveRequest r) {
    final decided = switch (r.status) {
      RequestStatus.approved => (
        'Demande approuvée',
        Icons.check,
        C.green,
        C.greenBg,
      ),
      RequestStatus.rejected => (
        'Demande refusée',
        Icons.close,
        C.red,
        C.redBg,
      ),
      RequestStatus.cancelled => (
        'Demande annulée',
        Icons.close,
        C.muted,
        C.grey,
      ),
      _ => ('En attente de validation', Icons.schedule, C.amber, C.amberBg),
    };
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Container(
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            color: C.navy,
            borderRadius: BorderRadius.circular(18),
          ),
          child: Column(
            children: [
              Text(r.type, style: ts(13, FontWeight.w600, C.lilac)),
              const SizedBox(height: 8),
              Text(dayCount(r.days), style: ts(30, w8, Colors.white)),
              Text(period(r.start, r.end), style: ts(14, w8, Colors.white)),
              const SizedBox(height: 10),
              StatusChip(r.status),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Panel(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Suivi', style: ts(14, w8)),
              const SizedBox(height: 10),
              _step('Demande envoyée', Icons.check, C.green, C.greenBg),
              const SizedBox(height: 10),
              _step(decided.$1, decided.$2, decided.$3, decided.$4),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Panel(
          child: Column(
            children: [
              Fact('Motif', (r.reason ?? '').isEmpty ? 'Aucun' : r.reason!),
              if (r.startHalfDay) const Fact('Début', 'Après-midi'),
              if (r.endHalfDay) const Fact('Fin', 'À midi'),
            ],
          ),
        ),
        // Un validateur voit aussi la demande : seul l'auteur peut l'annuler.
        Loader<List<LeaveRequest>>(
          load: (api) => api.requests(),
          builder: (context, mine) {
            if (!mine.any((m) => m.id == r.id) ||
                !r.cancellableOn(dateOnly(DateTime.now()))) {
              return const SizedBox.shrink();
            }
            return Padding(
              padding: const EdgeInsets.only(top: 14),
              child: ActionButton(
                'Annuler la demande',
                outlined: true,
                onPressed: () => _cancel(context),
              ),
            );
          },
        ),
      ],
    );
  }

  Future<void> _cancel(BuildContext context) async {
    final session = SessionScope.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Annuler la demande ?'),
        content: const Text('Les jours seront rendus à votre solde.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Non'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Oui, annuler'),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    await session.api.cancel(requestId);
    session.changed();
  }

  Widget _step(String label, IconData icon, Color color, Color background) =>
      Row(
        children: [
          CircleAvatar(
            radius: 15,
            backgroundColor: background,
            child: Icon(icon, size: 16, color: color),
          ),
          const SizedBox(width: 10),
          Expanded(child: Text(label, style: ts(13, w8))),
        ],
      );
}
