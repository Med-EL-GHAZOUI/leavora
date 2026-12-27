import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:intl/date_symbol_data_local.dart';

import 'api/api.dart';
import 'screens/auth.dart';
import 'screens/shell.dart';
import 'session.dart';
import 'theme.dart';

/// Par défaut : téléphone ou émulateur relié avec `adb reverse tcp:8080 tcp:8080`.
const apiUrl = String.fromEnvironment(
  'API_URL',
  defaultValue: 'http://127.0.0.1:8080',
);

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await initializeDateFormatting('fr_FR');
  final session = Session(Api(baseUrl: apiUrl), const SecureTokenStore());
  await session.restore();
  runApp(
    LeavoraApp(session: session, fontFamily: GoogleFonts.manrope().fontFamily),
  );
}

class LeavoraApp extends StatefulWidget {
  const LeavoraApp({super.key, required this.session, this.fontFamily});
  final Session session;
  final String? fontFamily;

  @override
  State<LeavoraApp> createState() => _LeavoraAppState();
}

class _LeavoraAppState extends State<LeavoraApp> {
  final _navigator = GlobalKey<NavigatorState>();
  late bool _loggedIn = widget.session.loggedIn;

  @override
  void initState() {
    super.initState();
    widget.session.addListener(_onSession);
  }

  @override
  void dispose() {
    widget.session.removeListener(_onSession);
    super.dispose();
  }

  /// Connexion ou déconnexion : on repart de la racine.
  void _onSession() {
    if (widget.session.loggedIn == _loggedIn) return;
    _navigator.currentState?.popUntil((route) => route.isFirst);
    setState(() => _loggedIn = widget.session.loggedIn);
  }

  @override
  Widget build(BuildContext context) => SessionScope(
    session: widget.session,
    child: MaterialApp(
      title: 'Leavora',
      debugShowCheckedModeBanner: false,
      navigatorKey: _navigator,
      theme: leavoraTheme(fontFamily: widget.fontFamily),
      locale: const Locale('fr', 'FR'),
      supportedLocales: const [Locale('fr', 'FR')],
      localizationsDelegates: GlobalMaterialLocalizations.delegates,
      home: _loggedIn ? const Shell() : const SplashScreen(),
    ),
  );
}
