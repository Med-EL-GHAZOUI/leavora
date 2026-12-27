import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:leavora_mobile/api/api.dart';
import 'package:leavora_mobile/main.dart';
import 'package:leavora_mobile/session.dart';

class MemoryStore implements TokenStore {
  Map<String, String>? saved;

  @override
  Future<Map<String, String>?> read() async => saved;

  @override
  Future<void> write(String token, String email) async =>
      saved = {'token': token, 'email': email};

  @override
  Future<void> clear() async => saved = null;
}

String _token(List<String> roles) {
  final claims = {'sub': 'u1', 'roles': roles, 'exp': 4102444800};
  final body = base64Url.encode(utf8.encode(jsonEncode(claims)));
  return 'e30.$body.x';
}

const _request = {
  'id': 'r1',
  'type': 'Congé annuel',
  'startDate': '2027-08-18',
  'endDate': '2027-08-24',
  'startHalfDay': false,
  'endHalfDay': false,
  'days': 4.0,
  'reason': 'Vacances en famille',
  'status': 'EN_ATTENTE',
};

final _routes = <String, Object>{
  'GET /leave-balances/me': [
    {
      'type': 'Congé annuel',
      'year': 2027,
      'acquired': 18.0,
      'taken': 5.0,
      'pending': 4.0,
      'available': 9.0,
    },
  ],
  'GET /leave-requests': [_request],
  'GET /leave-requests/r1': _request,
  'GET /leave-types': [
    {'id': 't1', 'code': 'ANNUAL', 'name': 'Congé annuel'},
    {'id': 't2', 'code': 'UNPAID', 'name': 'Congé sans solde'},
  ],
  'GET /approvals': [
    {
      'approvalId': 'a1',
      'requestId': 'r9',
      'employee': 'Yasmine Benali',
      'type': 'Congé annuel',
      'startDate': '2027-09-06',
      'endDate': '2027-09-06',
      'days': 1.0,
      'reason': 'Démarche administrative',
      'step': 1,
    },
  ],
  'GET /notifications': [
    {
      'id': 'n1',
      'type': 'APPROVAL_REQUIRED',
      'requestId': 'r9',
      'createdAt': '2027-06-27T09:14:00Z',
    },
  ],
};

/// Les appels reçus, avec leur corps.
final _calls = <String, String>{};
int _status = 200;

Session _session() {
  final client = MockClient((request) async {
    final key =
        '${request.method} ${request.url.path.replaceFirst('/api/v1', '')}';
    _calls[key] = request.body;
    if (key == 'POST /auth/login') {
      if (!request.body.contains('bon-secret')) return http.Response('', 401);
      return http.Response(
        jsonEncode({
          'accessToken': _token(['MANAGER', 'EMPLOYEE']),
        }),
        200,
      );
    }
    if (_status != 200) return http.Response('', _status);
    if (key.startsWith('POST /approvals/')) return http.Response('', 204);
    final body = _routes[key];
    if (body == null) return http.Response('', 404);
    return http.Response.bytes(utf8.encode(jsonEncode(body)), 200);
  });
  return Session(Api(baseUrl: 'http://api', client: client), MemoryStore());
}

Future<Session> _open(WidgetTester tester, {bool loggedIn = true}) async {
  tester.view.physicalSize = const Size(360, 780);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final session = _session();
  if (loggedIn) await session.login('karim.alaoui@demo.test', 'bon-secret');
  await tester.pumpWidget(LeavoraApp(session: session));
  await tester.pumpAndSettle();
  return session;
}

Future<void> _tap(WidgetTester tester, Finder finder) async {
  await tester.ensureVisible(finder.first);
  await tester.tap(finder.first);
  await tester.pumpAndSettle();
}

void main() {
  setUpAll(() => initializeDateFormatting('fr_FR'));
  setUp(() {
    _calls.clear();
    _status = 200;
  });

  testWidgets('connexion : refus puis accueil', (tester) async {
    await _open(tester, loggedIn: false);
    await _tap(tester, find.text('Commencer'));
    await tester.enterText(find.byKey(const Key('email')), 'a@demo.test');
    await tester.enterText(find.byKey(const Key('password')), 'mauvais');
    await _tap(tester, find.text('Se connecter'));
    expect(find.text('E-mail ou mot de passe incorrect.'), findsOneWidget);

    await tester.enterText(find.byKey(const Key('password')), 'bon-secret');
    await _tap(tester, find.text('Se connecter'));
    expect(find.text('Bonjour, A'), findsOneWidget);
    expect(find.text('Solde 2027 : 18 jours'), findsOneWidget);
  });

  testWidgets('tous les écrans s’affichent sur un petit téléphone', (
    tester,
  ) async {
    await _open(tester);
    Future<void> back() => _tap(tester, find.byTooltip('Retour').hitTestable());

    await _tap(tester, find.text('Détail des soldes'));
    expect(find.text('Mes soldes'), findsOneWidget);
    await back();
    // l'accueil a défilé : remonter jusqu'à l'en-tête
    await tester.drag(find.text('Prochain congé'), const Offset(0, 500));
    await tester.pumpAndSettle();
    await _tap(tester, find.byTooltip('Notifications'));
    expect(find.text('Demande à valider'), findsOneWidget);
    await back();

    await _tap(tester, find.text('Demandes'));
    expect(find.text('Mes demandes'), findsOneWidget);
    await _tap(tester, find.text('Vacances en famille').hitTestable());
    expect(find.text('Annuler la demande'), findsOneWidget);
    await back();

    await _tap(tester, find.text('Calendrier'));
    expect(find.text('Mes congés ce mois'), findsOneWidget);

    await _tap(tester, find.byTooltip('Nouvelle demande'));
    expect(find.text('Choisissez les dates.'), findsOneWidget);
    await back();

    await _tap(tester, find.text('Profil'));
    expect(find.text('Karim Alaoui'), findsOneWidget);
    await _tap(tester, find.text('Mot de passe'));
    expect(find.text('Mot de passe oublié ?'), findsOneWidget);
    await back();
    await _tap(tester, find.text('Espace manager'));
    expect(find.text('À valider (1)'), findsOneWidget);
  });

  testWidgets('le refus exige un motif et l’envoie', (tester) async {
    await _open(tester);
    await _tap(tester, find.text('Profil'));
    await _tap(tester, find.text('Espace manager'));
    await _tap(tester, find.text('Refuser'));

    final confirm = find.widgetWithText(FilledButton, 'Confirmer le refus');
    expect(tester.widget<FilledButton>(confirm).onPressed, isNull);
    await tester.enterText(find.byType(TextField), 'Livraison prévue');
    await tester.pump();
    await _tap(tester, confirm);
    expect(jsonDecode(_calls['POST /approvals/a1/reject']!), {
      'comment': 'Livraison prévue',
    });
  });

  testWidgets('un jeton expiré ramène à l’écran d’accueil', (tester) async {
    final session = await _open(tester);
    _status = 401;
    session.changed();
    await tester.pumpAndSettle();
    expect(find.text('Commencer'), findsOneWidget);
    expect(session.loggedIn, isFalse);
  });
}
