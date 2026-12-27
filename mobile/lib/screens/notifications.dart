import 'package:flutter/material.dart';

import '../api/api.dart';
import '../api/models.dart';
import '../format.dart';
import '../theme.dart';
import '../widgets.dart';
import 'detail.dart';
import 'team.dart';

typedef _Data = (
  List<AppNotification>,
  List<LeaveRequest>,
  List<PendingApproval>,
);

class NotificationsScreen extends StatelessWidget {
  const NotificationsScreen({super.key});

  // L'API ne renvoie que l'identifiant de la demande : le texte est complété ici.
  static Future<_Data> _load(Api api) async =>
      (api.notifications(), api.requests(), api.approvals()).wait;

  @override
  Widget build(BuildContext context) => ScreenPage(
    title: 'Notifications',
    children: [
      Loader<_Data>(
        load: _load,
        builder: (context, data) {
          final (items, mine, approvals) = data;
          if (items.isEmpty) return const Empty('Aucune notification.');
          return Column(
            children: [
              for (final n in items) ...[
                _card(context, n, mine, approvals),
                const SizedBox(height: 10),
              ],
            ],
          );
        },
      ),
    ],
  );

  Widget _card(
    BuildContext context,
    AppNotification n,
    List<LeaveRequest> mine,
    List<PendingApproval> approvals,
  ) {
    final own = mine.where((r) => r.id == n.requestId).firstOrNull;
    final approval = approvals
        .where((a) => a.requestId == n.requestId)
        .firstOrNull;
    final about = own == null ? '' : ' du ${period(own.start, own.end)}';

    final (title, body, icon, color, background) = switch (n.type) {
      'APPROVAL_REQUIRED' => (
        'Demande à valider',
        approval == null
            ? 'Cette demande n’attend plus votre décision.'
            : '${approval.employee} · ${approval.type}, '
                  '${period(approval.start, approval.end)}.',
        Icons.schedule,
        C.amber,
        C.amberBg,
      ),
      'REQUEST_APPROVED' => (
        'Demande approuvée',
        'Votre congé$about est validé.',
        Icons.check,
        C.green,
        C.greenBg,
      ),
      'REQUEST_REJECTED' => (
        'Demande refusée',
        'Votre congé$about a été refusé.',
        Icons.close,
        C.red,
        C.redBg,
      ),
      _ => (
        'Notification',
        'Mise à jour d’une demande.',
        Icons.notifications_outlined,
        C.link,
        C.tint,
      ),
    };
    final VoidCallback? onTap = own != null
        ? () => Navigator.of(context).push(
            MaterialPageRoute(builder: (_) => DetailScreen(requestId: own.id)),
          )
        : approval != null
        ? () => Navigator.of(
            context,
          ).push(MaterialPageRoute(builder: (_) => const TeamScreen()))
        : null;
    return Panel(
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          IconTile(icon, color: color, background: background),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title, style: ts(13, w8)),
                Text(body, style: ts(12, FontWeight.w600, C.muted)),
                const SizedBox(height: 4),
                Text(stamp(n.createdAt), style: ts(11, w7, C.muted)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
