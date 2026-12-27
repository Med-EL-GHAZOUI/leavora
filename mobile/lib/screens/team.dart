import 'package:flutter/material.dart';

import '../api/models.dart';
import '../format.dart';
import '../session.dart';
import '../theme.dart';
import '../widgets.dart';

/// Demandes qui attendent la décision de l'utilisateur.
class TeamScreen extends StatelessWidget {
  const TeamScreen({super.key});

  @override
  Widget build(BuildContext context) => ScreenPage(
    title: 'Mon équipe',
    children: [
      Loader<List<PendingApproval>>(
        load: (api) => api.approvals(),
        builder: (context, pending) => Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('À valider (${pending.length})', style: ts(16, w8)),
            const SizedBox(height: 10),
            if (pending.isEmpty) const Empty('Aucune demande en attente.'),
            for (final a in pending) ...[
              _card(context, a),
              const SizedBox(height: 10),
            ],
          ],
        ),
      ),
    ],
  );

  Widget _card(BuildContext context, PendingApproval a) {
    final session = SessionScope.of(context);
    return Panel(
      key: ValueKey(a.approvalId),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          ApprovalSummary(a),
          if ((a.reason ?? '').isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(a.reason!, style: ts(12, FontWeight.w600, C.muted)),
          ],
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: () => Navigator.of(context).push(
                    MaterialPageRoute(
                      builder: (_) => RejectScreen(approval: a),
                    ),
                  ),
                  child: const Text('Refuser'),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: ActionButton(
                  'Approuver',
                  onPressed: () async {
                    await session.api.approve(a.approvalId);
                    session.changed();
                  },
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class ApprovalSummary extends StatelessWidget {
  const ApprovalSummary(this.approval, {super.key});
  final PendingApproval approval;

  @override
  Widget build(BuildContext context) => Row(
    children: [
      Avatar(initialsOf(approval.employee)),
      const SizedBox(width: 10),
      Expanded(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(approval.employee, style: ts(14, w8)),
            Text(
              '${approval.type} · ${period(approval.start, approval.end)} · '
              '${number(approval.days)} j',
              style: ts(12, FontWeight.w600, C.muted),
            ),
          ],
        ),
      ),
    ],
  );
}

class RejectScreen extends StatefulWidget {
  const RejectScreen({super.key, required this.approval});
  final PendingApproval approval;

  @override
  State<RejectScreen> createState() => _RejectScreenState();
}

class _RejectScreenState extends State<RejectScreen> {
  final _comment = TextEditingController();

  @override
  void dispose() {
    _comment.dispose();
    super.dispose();
  }

  Future<void> _reject() async {
    final session = SessionScope.of(context);
    final navigator = Navigator.of(context);
    await session.api.reject(widget.approval.approvalId, _comment.text.trim());
    session.changed();
    navigator.pop();
  }

  @override
  Widget build(BuildContext context) => ScreenPage(
    title: 'Refuser la demande',
    children: [
      Panel(child: ApprovalSummary(widget.approval)),
      const SizedBox(height: 16),
      Text('Motif du refus (obligatoire)', style: ts(14, w8)),
      const SizedBox(height: 8),
      TextField(
        controller: _comment,
        minLines: 3,
        maxLines: 6,
        maxLength: 1000,
        onChanged: (_) => setState(() {}),
      ),
      Text(
        'Les ${dayCount(widget.approval.days)} réservés seront libérés.',
        style: ts(12, FontWeight.w600, C.muted),
      ),
      const SizedBox(height: 16),
      ActionButton(
        'Confirmer le refus',
        color: C.red,
        onPressed: _comment.text.trim().isEmpty ? null : _reject,
      ),
    ],
  );
}
