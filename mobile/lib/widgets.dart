import 'package:flutter/material.dart';

import 'api/api.dart';
import 'api/models.dart';
import 'session.dart';
import 'theme.dart';

TextStyle ts(
  double size, [
  FontWeight weight = FontWeight.w600,
  Color color = C.navy,
]) => TextStyle(fontSize: size, fontWeight: weight, color: color);

const w7 = FontWeight.w700;
const w8 = FontWeight.w800;

/// Logo tracé d'après le SVG des maquettes.
class Logo extends StatelessWidget {
  const Logo({super.key, this.size = 34, this.stem = C.navy});
  final double size;
  final Color stem;

  @override
  Widget build(BuildContext context) => CustomPaint(
    size: Size(size, size * 800 / 840),
    painter: _LogoPainter(stem),
  );
}

class _LogoPainter extends CustomPainter {
  _LogoPainter(this.stem);
  final Color stem;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.width / 840);
    canvas.translate(-546, -547);
    final shader = const LinearGradient(
      begin: Alignment.topLeft,
      end: Alignment.bottomRight,
      colors: [C.cyan, C.blue],
    ).createShader(const Rect.fromLTRB(620, 640, 1250, 1180));
    Paint stroke(double width) => Paint()
      ..shader = shader
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeWidth = width;

    final frame = Path()
      ..moveTo(804, 1287)
      ..lineTo(664, 1287)
      ..cubicTo(616, 1287, 578, 1248, 578, 1200)
      ..lineTo(578, 748)
      ..cubicTo(578, 700, 616, 661, 664, 661)
      ..lineTo(1267, 661)
      ..cubicTo(1315, 661, 1354, 700, 1354, 748)
      ..lineTo(1354, 1200)
      ..cubicTo(1354, 1248, 1315, 1287, 1267, 1287)
      ..lineTo(1128, 1287);
    canvas.drawPath(frame, stroke(40));
    canvas.drawLine(const Offset(855, 617), const Offset(855, 706), stroke(58));
    canvas.drawLine(
      const Offset(1077, 617),
      const Offset(1077, 706),
      stroke(58),
    );
    canvas.drawRect(
      const Rect.fromLTWH(914, 1030, 98, 274),
      Paint()..color = stem,
    );
    final check = Path()
      ..moveTo(963, 942)
      ..lineTo(1137, 767)
      ..cubicTo(1157, 747, 1190, 747, 1210, 767)
      ..cubicTo(1229, 787, 1229, 818, 1210, 838)
      ..lineTo(999, 1048)
      ..cubicTo(979, 1069, 947, 1069, 927, 1048)
      ..lineTo(784, 905)
      ..cubicTo(822, 865, 885, 863, 923, 902)
      ..close();
    canvas.drawPath(check, Paint()..shader = shader);
  }

  @override
  bool shouldRepaint(_LogoPainter oldDelegate) => oldDelegate.stem != stem;
}

class CircleButton extends StatelessWidget {
  const CircleButton(
    this.icon, {
    super.key,
    required this.onTap,
    required this.label,
    this.dark = false,
  });
  final IconData icon;
  final VoidCallback onTap;
  final String label;
  final bool dark;

  @override
  Widget build(BuildContext context) => IconButton(
    onPressed: onTap,
    tooltip: label,
    icon: Icon(icon, size: 21),
    style: IconButton.styleFrom(
      fixedSize: const Size(44, 44),
      backgroundColor: dark ? C.navySoft : Colors.white,
      foregroundColor: dark ? Colors.white : C.navy,
      side: BorderSide(color: dark ? C.navySoft : C.line),
    ),
  );
}

/// En-tête « retour · titre ».
class Header extends StatelessWidget {
  const Header(this.title, {super.key, this.dark = false});
  final String title;
  final bool dark;

  @override
  Widget build(BuildContext context) => Row(
    children: [
      SizedBox(
        width: 48,
        child: Navigator.of(context).canPop()
            ? CircleButton(
                Icons.arrow_back,
                dark: dark,
                label: 'Retour',
                onTap: () => Navigator.of(context).pop(),
              )
            : null,
      ),
      Expanded(
        child: Text(
          title,
          textAlign: TextAlign.center,
          style: ts(17, w8, dark ? Colors.white : C.navy),
        ),
      ),
      const SizedBox(width: 48),
    ],
  );
}

/// Page défilante d'un écran secondaire.
class ScreenPage extends StatelessWidget {
  const ScreenPage({super.key, required this.title, required this.children});
  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Scaffold(
    body: SafeArea(
      child: ListView(
        padding: const EdgeInsets.fromLTRB(20, 16, 20, 24),
        children: [Header(title), const SizedBox(height: 16), ...children],
      ),
    ),
  );
}

class Panel extends StatelessWidget {
  const Panel({
    super.key,
    required this.child,
    this.color = Colors.white,
    this.border = C.line,
    this.padding = const EdgeInsets.all(14),
    this.onTap,
  });
  final Widget child;
  final Color color;
  final Color border;
  final EdgeInsets padding;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => Material(
    color: color,
    clipBehavior: Clip.antiAlias,
    shape: RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(18),
      side: BorderSide(color: border),
    ),
    child: InkWell(
      onTap: onTap,
      child: Padding(padding: padding, child: child),
    ),
  );
}

/// Lignes séparées par un trait, dans un même cadre.
class PanelList extends StatelessWidget {
  const PanelList({super.key, required this.children});
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Panel(
    padding: EdgeInsets.zero,
    child: Column(
      children: [
        for (final (i, child) in children.indexed) ...[
          if (i > 0) const Divider(height: 1, color: C.line),
          child,
        ],
      ],
    ),
  );
}

class StatusChip extends StatelessWidget {
  const StatusChip(this.status, {super.key});
  final RequestStatus status;

  @override
  Widget build(BuildContext context) {
    final (color, background, icon) = switch (status) {
      RequestStatus.pending => (C.amber, C.amberBg, Icons.schedule),
      RequestStatus.approved => (C.green, C.greenBg, Icons.check),
      RequestStatus.rejected => (C.red, C.redBg, Icons.close),
      _ => (C.muted, C.grey, Icons.close),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(99),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 13, color: color),
          const SizedBox(width: 5),
          Text(status.label, style: ts(12, w7, color)),
        ],
      ),
    );
  }
}

class Avatar extends StatelessWidget {
  const Avatar(
    this.initials, {
    super.key,
    this.size = 40,
    this.background = C.avatar,
    this.color = C.navy,
  });
  final String initials;
  final double size;
  final Color background;
  final Color color;

  @override
  Widget build(BuildContext context) => CircleAvatar(
    radius: size / 2,
    backgroundColor: background,
    child: Text(initials, style: ts(size * .32, w8, color)),
  );
}

String initialsOf(String name) => name
    .split(' ')
    .where((w) => w.isNotEmpty)
    .take(2)
    .map((w) => w[0])
    .join()
    .toUpperCase();

class IconTile extends StatelessWidget {
  const IconTile(
    this.icon, {
    super.key,
    this.color = C.link,
    this.background = C.tint,
  });
  final IconData icon;
  final Color color;
  final Color background;

  @override
  Widget build(BuildContext context) => Container(
    width: 42,
    height: 42,
    decoration: BoxDecoration(
      color: background,
      borderRadius: BorderRadius.circular(13),
    ),
    child: Icon(icon, size: 20, color: color),
  );
}

IconData typeIcon(String type) {
  final name = type.toLowerCase();
  if (name.contains('annuel')) return Icons.wb_sunny_outlined;
  if (name.contains('récup')) return Icons.schedule;
  if (name.contains('maladie')) return Icons.medical_services_outlined;
  return Icons.description_outlined;
}

/// Ligne « libellé … valeur ».
class Fact extends StatelessWidget {
  const Fact(this.label, this.value, {super.key, this.color = C.navy});
  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 4),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: ts(13, FontWeight.w600, C.muted)),
        const SizedBox(width: 12),
        Expanded(
          child: Text(
            value,
            textAlign: TextAlign.right,
            style: ts(13, w8, color),
          ),
        ),
      ],
    ),
  );
}

class Empty extends StatelessWidget {
  const Empty(this.text, {super.key});
  final String text;

  @override
  Widget build(BuildContext context) => Panel(
    child: SizedBox(
      width: double.infinity,
      child: Text(
        text,
        textAlign: TextAlign.center,
        style: ts(13, FontWeight.w600, C.muted),
      ),
    ),
  );
}

void toast(BuildContext context, String message) =>
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));

/// Charge des données de l'API, et les recharge après chaque écriture.
class Loader<T> extends StatefulWidget {
  const Loader({super.key, required this.load, required this.builder});
  final Future<T> Function(Api api) load;
  final Widget Function(BuildContext context, T data) builder;

  @override
  State<Loader<T>> createState() => _LoaderState<T>();
}

class _LoaderState<T> extends State<Loader<T>> {
  late final Session _session = SessionScope.of(context);
  T? _data;
  Object? _error;
  int _generation = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _reload());
    _session.revision.addListener(_reload);
  }

  @override
  void dispose() {
    _session.revision.removeListener(_reload);
    super.dispose();
  }

  Future<void> _reload() async {
    if (!mounted || !_session.loggedIn) return;
    final generation = ++_generation;
    try {
      final data = await widget.load(_session.api);
      if (!mounted || generation != _generation) return;
      setState(() {
        _data = data;
        _error = null;
      });
    } catch (error) {
      if (!mounted || generation != _generation) return;
      setState(() => _error = error);
    }
  }

  @override
  Widget build(BuildContext context) {
    final data = _data;
    if (_error != null) {
      return Padding(
        padding: const EdgeInsets.symmetric(vertical: 24),
        child: Column(
          children: [
            Text(
              '$_error',
              textAlign: TextAlign.center,
              style: ts(14, w7, C.red),
            ),
            TextButton(onPressed: _reload, child: const Text('Réessayer')),
          ],
        ),
      );
    }
    if (data == null) {
      return const Padding(
        padding: EdgeInsets.all(32),
        child: Center(child: CircularProgressIndicator()),
      );
    }
    return widget.builder(context, data);
  }
}

/// Bouton principal qui se bloque pendant l'appel et affiche l'erreur.
class ActionButton extends StatefulWidget {
  const ActionButton(
    this.label, {
    super.key,
    required this.onPressed,
    this.color,
    this.outlined = false,
  });
  final String label;
  final Future<void> Function()? onPressed;
  final Color? color;
  final bool outlined;

  @override
  State<ActionButton> createState() => _ActionButtonState();
}

class _ActionButtonState extends State<ActionButton> {
  bool _busy = false;

  Future<void> _run() async {
    setState(() => _busy = true);
    try {
      await widget.onPressed!();
    } on ApiException catch (e) {
      if (mounted) toast(context, e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final onPressed = widget.onPressed == null || _busy ? null : _run;
    final child = _busy
        ? const SizedBox.square(
            dimension: 20,
            child: CircularProgressIndicator(strokeWidth: 2.5),
          )
        : Text(widget.label);
    if (widget.outlined) {
      return OutlinedButton(onPressed: onPressed, child: child);
    }
    return FilledButton(
      onPressed: onPressed,
      style: widget.color == null
          ? null
          : FilledButton.styleFrom(backgroundColor: widget.color),
      child: child,
    );
  }
}
