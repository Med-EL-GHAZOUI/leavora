import 'package:flutter/material.dart';

import '../api/models.dart';
import '../format.dart';
import '../session.dart';
import '../theme.dart';
import '../widgets.dart';
import 'balances.dart';
import 'detail.dart';
import 'notifications.dart';

class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key, required this.onShowRequests});
  final VoidCallback onShowRequests;

  @override
  Widget build(BuildContext context) {
    final session = SessionScope.of(context);
    return RefreshIndicator(
      onRefresh: () async => session.changed(),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(20, 16, 20, 32),
        children: [
          Row(
            children: [
              const Logo(),
              const SizedBox(width: 8),
              Text('Leavora', style: ts(19, w8)),
              const Spacer(),
              CircleButton(
                Icons.notifications_outlined,
                label: 'Notifications',
                onTap: () => Navigator.of(context).push(
                  MaterialPageRoute(
                    builder: (_) => const NotificationsScreen(),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('Bonjour, ${session.firstName}', style: ts(22, w8)),
                    Text(
                      'Voici votre espace congés',
                      style: ts(13, FontWeight.w600, C.muted),
                    ),
                  ],
                ),
              ),
              Avatar(
                session.initials,
                size: 48,
                background: C.navy,
                color: C.cyan,
              ),
            ],
          ),
          const SizedBox(height: 14),
          Loader<(List<Balance>, List<LeaveRequest>)>(
            load: (api) => (api.balances(), api.requests()).wait,
            builder: (context, data) => _content(context, data.$1, data.$2),
          ),
        ],
      ),
    );
  }

  Widget _content(
    BuildContext context,
    List<Balance> balances,
    List<LeaveRequest> all,
  ) {
    final today = dateOnly(DateTime.now());
    final main = mainBalance(balances, today.year);
    final upcoming =
        all
            .where(
              (r) =>
                  !r.end.isBefore(today) &&
                  (r.status == RequestStatus.pending ||
                      r.status == RequestStatus.approved),
            )
            .toList()
          ..sort((a, b) => a.start.compareTo(b.start));
    void open(LeaveRequest r) => Navigator.of(
      context,
    ).push(MaterialPageRoute(builder: (_) => DetailScreen(requestId: r.id)));

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (main == null)
          const Empty('Aucun solde ouvert pour le moment.')
        else ...[
          Row(
            children: [
              Expanded(
                child: _figure('Disponibles', main.available, dark: true),
              ),
              const SizedBox(width: 12),
              Expanded(child: _figure('Pris', main.taken)),
            ],
          ),
          const SizedBox(height: 12),
          Panel(
            child: Column(
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        'Solde ${main.year} : ${dayCount(main.total)}',
                        style: ts(13, w8),
                      ),
                    ),
                    TextButton(
                      onPressed: () => Navigator.of(context).push(
                        MaterialPageRoute(
                          builder: (_) => const BalancesScreen(),
                        ),
                      ),
                      child: const Text('Détail des soldes'),
                    ),
                  ],
                ),
                SegmentBar(
                  total: main.total,
                  parts: [(main.taken, C.blue), (main.pending, C.amberBar)],
                ),
              ],
            ),
          ),
        ],
        const SizedBox(height: 16),
        Text('Prochain congé', style: ts(16, w8)),
        const SizedBox(height: 10),
        if (upcoming.isEmpty)
          const Empty('Aucun congé à venir.')
        else
          _next(upcoming.first, () => open(upcoming.first)),
        const SizedBox(height: 12),
        Row(
          children: [
            Expanded(child: Text('Dernières demandes', style: ts(16, w8))),
            TextButton(
              onPressed: onShowRequests,
              child: const Text('Voir tout'),
            ),
          ],
        ),
        if (all.isEmpty)
          const Empty('Vous n’avez pas encore de demande.')
        else
          PanelList(
            children: [
              for (final r in all.take(3))
                ListTile(
                  onTap: () => open(r),
                  leading: IconTile(typeIcon(r.type)),
                  title: Text(r.type, style: ts(14, w8)),
                  subtitle: Text(
                    period(r.start, r.end),
                    style: ts(12, FontWeight.w600, C.muted),
                  ),
                  trailing: Column(
                    mainAxisAlignment: MainAxisAlignment.center,
                    crossAxisAlignment: CrossAxisAlignment.end,
                    children: [
                      Text('${number(r.days)} j', style: ts(13, w8)),
                      const SizedBox(height: 4),
                      StatusChip(r.status),
                    ],
                  ),
                ),
            ],
          ),
      ],
    );
  }

  Widget _figure(String label, double value, {bool dark = false}) => Container(
    padding: const EdgeInsets.all(14),
    decoration: BoxDecoration(
      color: dark ? C.navy : Colors.white,
      borderRadius: BorderRadius.circular(18),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: ts(12, w7, dark ? C.cyan : C.muted)),
        Text.rich(
          TextSpan(
            children: [
              TextSpan(
                text: number(value),
                style: ts(28, w8, dark ? Colors.white : C.navy),
              ),
              TextSpan(
                text: value >= 2 ? ' jours' : ' jour',
                style: ts(13, w7, dark ? Colors.white : C.navy),
              ),
            ],
          ),
        ),
      ],
    ),
  );

  Widget _next(LeaveRequest r, VoidCallback onTap) => Panel(
    color: C.tint,
    border: C.tintLine,
    onTap: onTap,
    child: Row(
      children: [
        Container(
          width: 46,
          padding: const EdgeInsets.symmetric(vertical: 4),
          decoration: BoxDecoration(
            color: Colors.white,
            borderRadius: BorderRadius.circular(12),
          ),
          child: Column(
            children: [
              Text('${r.start.day}', style: ts(18, w8)),
              Text(shortMonth(r.start), style: ts(10, w8, C.link)),
            ],
          ),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('${r.type} · ${dayCount(r.days)}', style: ts(14, w8)),
              Text(
                period(r.start, r.end),
                style: ts(12, FontWeight.w600, C.muted),
              ),
            ],
          ),
        ),
        const SizedBox(width: 8),
        StatusChip(r.status),
      ],
    ),
  );
}
