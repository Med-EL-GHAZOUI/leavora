import 'package:flutter/material.dart';

import '../api/api.dart';
import '../api/models.dart';
import '../format.dart';
import '../session.dart';
import '../theme.dart';
import '../widgets.dart';
import 'detail.dart';

class NewRequestScreen extends StatelessWidget {
  const NewRequestScreen({super.key});

  @override
  Widget build(BuildContext context) => ScreenPage(
    title: 'Nouvelle demande',
    children: [
      Loader<(List<LeaveType>, List<Balance>)>(
        load: (api) => (api.leaveTypes(), api.balances()).wait,
        builder: (context, data) => data.$1.isEmpty
            ? const Empty('Aucun type de congé n’est configuré.')
            : _Form(types: data.$1, balances: data.$2),
      ),
    ],
  );
}

enum _Half { morning, afternoon }

class _Form extends StatefulWidget {
  const _Form({required this.types, required this.balances});
  final List<LeaveType> types;
  final List<Balance> balances;

  @override
  State<_Form> createState() => _FormState();
}

class _FormState extends State<_Form> {
  late LeaveType _type = widget.types.firstWhere(
    (t) => t.code == 'ANNUAL',
    orElse: () => widget.types.first,
  );
  DateTime? _start;
  DateTime? _end;
  _Half? _half;
  final _reason = TextEditingController();

  double? _days;
  String? _previewError;
  int _generation = 0;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  bool get _startHalfDay => _half == _Half.afternoon;
  bool get _endHalfDay => _half == _Half.morning;

  void _change(VoidCallback update) {
    setState(() {
      update();
      _days = null;
      _previewError = null;
    });
    _preview();
  }

  Future<void> _preview() async {
    final generation = ++_generation;
    final start = _start, end = _end;
    if (start == null || end == null) return;
    try {
      final days = await SessionScope.of(context).api.preview(
        leaveTypeId: _type.id,
        start: start,
        end: end,
        startHalfDay: _startHalfDay,
        endHalfDay: _endHalfDay,
      );
      if (mounted && generation == _generation) setState(() => _days = days);
    } on ApiException catch (e) {
      if (mounted && generation == _generation) {
        setState(() => _previewError = e.message);
      }
    }
  }

  Future<void> _pick({required bool start}) async {
    final today = dateOnly(DateTime.now());
    final first = start ? today : (_start ?? today);
    final current = start ? _start : _end;
    final picked = await showDatePicker(
      context: context,
      initialDate: current != null && !current.isBefore(first)
          ? current
          : first,
      firstDate: first,
      lastDate: DateTime(today.year + 1, 12, 31),
    );
    if (picked == null) return;
    _change(() {
      if (start) {
        _start = picked;
        if (_half != null || _end == null || _end!.isBefore(picked)) {
          _end = picked;
        }
      } else {
        _end = picked;
        _start ??= picked;
      }
    });
  }

  Future<void> _submit() async {
    final session = SessionScope.of(context);
    final navigator = Navigator.of(context);
    final reason = _reason.text.trim();
    final request = await session.api.submit(
      leaveTypeId: _type.id,
      start: _start!,
      end: _end!,
      startHalfDay: _startHalfDay,
      endHalfDay: _endHalfDay,
      reason: reason.isEmpty ? null : reason,
    );
    session.changed();
    navigator.pushReplacement(
      MaterialPageRoute(builder: (_) => ConfirmationScreen(request: request)),
    );
  }

  @override
  Widget build(BuildContext context) {
    final ready = _days != null && _days! > 0;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text('Type de congé', style: ts(14, w8)),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            for (final type in widget.types)
              _choice(
                type.name,
                type.id == _type.id,
                () => _change(() => _type = type),
              ),
          ],
        ),
        const SizedBox(height: 12),
        Row(
          children: [
            Expanded(child: _date('Du', _start, () => _pick(start: true))),
            if (_half == null) ...[
              const SizedBox(width: 10),
              Expanded(child: _date('Au', _end, () => _pick(start: false))),
            ],
          ],
        ),
        const SizedBox(height: 12),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            _choice(
              'Journées',
              _half == null,
              () => _change(() => _half = null),
            ),
            _choice(
              'Matin',
              _half == _Half.morning,
              () => _change(() => _setHalf(_Half.morning)),
            ),
            _choice(
              'Après-midi',
              _half == _Half.afternoon,
              () => _change(() => _setHalf(_Half.afternoon)),
            ),
          ],
        ),
        const SizedBox(height: 12),
        _summary(),
        const SizedBox(height: 12),
        Text('Motif', style: ts(14, w8)),
        const SizedBox(height: 8),
        TextField(
          controller: _reason,
          maxLength: 1000,
          minLines: 1,
          maxLines: 4,
          decoration: const InputDecoration(
            hintText: 'Facultatif',
            counterText: '',
          ),
        ),
        const SizedBox(height: 12),
        OutlinedButton.icon(
          onPressed: () => toast(
            context,
            'L’envoi de justificatifs n’est pas encore disponible.',
          ),
          style: OutlinedButton.styleFrom(
            foregroundColor: C.navy,
            side: const BorderSide(color: C.line),
          ),
          icon: const Icon(Icons.description_outlined, size: 18),
          label: const Text('Joindre un justificatif (facultatif)'),
        ),
        const SizedBox(height: 10),
        ActionButton('Envoyer la demande', onPressed: ready ? _submit : null),
      ],
    );
  }

  void _setHalf(_Half half) {
    _half = half;
    _end = _start;
  }

  Widget _choice(String label, bool selected, VoidCallback onTap) => ChoiceChip(
    label: Text(label),
    selected: selected,
    onSelected: (_) => onTap(),
    showCheckmark: false,
    selectedColor: C.navy,
    backgroundColor: Colors.white,
    labelStyle: ts(13, w7, selected ? Colors.white : C.navy),
    side: BorderSide(color: selected ? C.navy : C.line),
    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 10),
  );

  Widget _date(String label, DateTime? value, VoidCallback onTap) => Panel(
    onTap: onTap,
    padding: const EdgeInsets.all(12),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: ts(12, w7, C.muted)),
        const SizedBox(height: 4),
        Row(
          children: [
            const Icon(Icons.calendar_today_outlined, size: 17, color: C.link),
            const SizedBox(width: 8),
            Flexible(
              child: Text(
                value == null ? 'Choisir' : longDate(value),
                style: ts(14, w8),
              ),
            ),
          ],
        ),
      ],
    ),
  );

  /// Le décompte vient du serveur : politique du type et jours fériés compris.
  Widget _summary() {
    final start = _start, end = _end, days = _days;
    Widget box(List<Widget> children) => Panel(
      color: C.tint,
      border: C.tintLine,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: children,
      ),
    );
    if (start == null || end == null) {
      return box([Text('Choisissez les dates.', style: ts(13, w7, C.muted))]);
    }
    if (_previewError != null) {
      return box([Text(_previewError!, style: ts(13, w7, C.red))]);
    }
    if (days == null) return box(const [LinearProgressIndicator()]);
    final calendar =
        DateTime.utc(
          end.year,
          end.month,
          end.day,
        ).difference(DateTime.utc(start.year, start.month, start.day)).inDays +
        1;
    final excluded = calendar - days - (_half == null ? 0 : 0.5);
    final balance = widget.balances
        .where((b) => b.type == _type.name && b.year == start.year)
        .firstOrNull;
    return box([
      Fact('Période choisie', dayCount(calendar.toDouble())),
      if (excluded > 0)
        Fact('Week-ends et jours fériés', '− ${dayCount(excluded)}'),
      const Divider(color: C.tintLine),
      Row(
        children: [
          Expanded(child: Text('Jours décomptés', style: ts(15, w8))),
          Text(dayCount(days), style: ts(22, w8)),
        ],
      ),
      if (balance != null)
        Fact(
          'Disponible après la demande',
          dayCount(balance.available - days),
          color: balance.available < days ? C.red : C.link,
        ),
      if (days <= 0)
        Text(
          'La période ne contient aucun jour à décompter.',
          style: ts(12, w7, C.red),
        ),
    ]);
  }
}

class ConfirmationScreen extends StatelessWidget {
  const ConfirmationScreen({super.key, required this.request});
  final LeaveRequest request;

  @override
  Widget build(BuildContext context) => Scaffold(
    body: SafeArea(
      child: ListView(
        padding: const EdgeInsets.fromLTRB(20, 80, 20, 24),
        children: [
          const Center(
            child: CircleAvatar(
              radius: 44,
              backgroundColor: C.greenBg,
              child: Icon(Icons.check, size: 44, color: C.green),
            ),
          ),
          const SizedBox(height: 20),
          Text(
            'Demande envoyée',
            textAlign: TextAlign.center,
            style: ts(22, w8),
          ),
          const SizedBox(height: 10),
          Text(
            'Votre validateur a été notifié. Vous serez prévenu à la décision.',
            textAlign: TextAlign.center,
            style: ts(14, FontWeight.w600, C.muted),
          ),
          const SizedBox(height: 20),
          Panel(
            child: Column(
              children: [
                Fact('Type', request.type),
                Fact('Période', period(request.start, request.end)),
                Fact('Jours réservés', dayCount(request.days), color: C.amber),
              ],
            ),
          ),
          const SizedBox(height: 40),
          FilledButton(
            onPressed: () => Navigator.of(context).pushReplacement(
              MaterialPageRoute(
                builder: (_) => DetailScreen(requestId: request.id),
              ),
            ),
            child: const Text('Suivre ma demande'),
          ),
          const SizedBox(height: 8),
          TextButton(
            onPressed: () => Navigator.of(context).popUntil((r) => r.isFirst),
            child: const Text('Retour à l’accueil'),
          ),
        ],
      ),
    ),
  );
}
