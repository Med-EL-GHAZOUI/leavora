import 'package:flutter/material.dart';

import '../api/models.dart';
import '../format.dart';
import '../session.dart';
import '../theme.dart';
import '../widgets.dart';
import 'detail.dart';

class RequestsScreen extends StatefulWidget {
  const RequestsScreen({super.key});

  @override
  State<RequestsScreen> createState() => _RequestsScreenState();
}

class _RequestsScreenState extends State<RequestsScreen> {
  static const _filters = [
    ('Toutes', null),
    ('En attente', RequestStatus.pending),
    ('Acceptées', RequestStatus.approved),
    ('Refusées', RequestStatus.rejected),
  ];
  RequestStatus? _filter;

  @override
  Widget build(BuildContext context) => RefreshIndicator(
    onRefresh: () async => SessionScope.of(context).changed(),
    child: ListView(
      padding: const EdgeInsets.fromLTRB(20, 16, 20, 32),
      children: [
        const Header('Mes demandes'),
        const SizedBox(height: 16),
        Container(
          padding: const EdgeInsets.all(4),
          decoration: BoxDecoration(
            color: C.grey,
            borderRadius: BorderRadius.circular(14),
          ),
          child: Row(
            children: [
              for (final (label, status) in _filters)
                Expanded(
                  child: GestureDetector(
                    onTap: () => setState(() => _filter = status),
                    child: Container(
                      height: 40,
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: _filter == status ? Colors.white : null,
                        borderRadius: BorderRadius.circular(11),
                      ),
                      child: Text(
                        label,
                        style: ts(12, w8, _filter == status ? C.navy : C.muted),
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Loader<List<LeaveRequest>>(
          load: (api) => api.requests(),
          builder: (context, all) {
            final shown = all
                .where((r) => _filter == null || r.status == _filter)
                .toList();
            if (shown.isEmpty) return const Empty('Aucune demande.');
            return Column(
              children: [
                for (final r in shown) ...[
                  _card(context, r),
                  const SizedBox(height: 10),
                ],
              ],
            );
          },
        ),
      ],
    ),
  );

  Widget _card(BuildContext context, LeaveRequest r) => Panel(
    onTap: () => Navigator.of(
      context,
    ).push(MaterialPageRoute(builder: (_) => DetailScreen(requestId: r.id))),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: Text(r.type, style: ts(14, w8))),
            StatusChip(r.status),
          ],
        ),
        const SizedBox(height: 8),
        Row(
          children: [
            Expanded(
              child: Text(
                period(r.start, r.end),
                style: ts(12, FontWeight.w600, C.muted),
              ),
            ),
            Text(dayCount(r.days), style: ts(13, w8)),
          ],
        ),
        if ((r.reason ?? '').isNotEmpty) ...[
          const SizedBox(height: 6),
          Text(
            r.reason!,
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: ts(12, FontWeight.w600, C.muted),
          ),
        ],
      ],
    ),
  );
}
