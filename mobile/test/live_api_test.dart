// Parcours complet contre une vraie API en profil « dev » et une base neuve :
// flutter test test/live_api_test.dart \
//   --dart-define=LIVE_API_URL=http://127.0.0.1:8080 \
//   --dart-define=LIVE_PASSWORD=<LEAVORA_DEMO_PASSWORD>
import 'package:flutter_test/flutter_test.dart';
import 'package:leavora_mobile/api/api.dart';
import 'package:leavora_mobile/api/models.dart';

const url = String.fromEnvironment('LIVE_API_URL');
const password = String.fromEnvironment('LIVE_PASSWORD');

Future<Api> login(String email) async {
  final api = Api(baseUrl: url);
  api.token = await api.login(email, password);
  return api;
}

void main() {
  test(
    'demande, validation manager puis RH, refus, annulation',
    () async {
      final employee = await login('yasmine@demo.test');
      final manager = await login('karim@demo.test');
      final hr = await login('salma@demo.test');

      final annual = (await employee.leaveTypes()).firstWhere(
        (t) => t.code == 'ANNUAL',
      );
      final start = DateTime(2027, 3, 1); // un lundi
      final end = DateTime(2027, 3, 5);
      expect(
        await employee.preview(leaveTypeId: annual.id, start: start, end: end),
        5,
      );
      expect(
        await employee.preview(
          leaveTypeId: annual.id,
          start: start,
          end: start,
          endHalfDay: true,
        ),
        0.5,
      );

      final sent = await employee.submit(
        leaveTypeId: annual.id,
        start: start,
        end: end,
        reason: 'Été à Fès',
      );
      expect(sent.status, RequestStatus.pending);
      expect(sent.reason, 'Été à Fès');
      expect((await employee.balances()).single.pending, 5);

      for (final validator in [manager, hr]) {
        final waiting = (await validator.approvals()).singleWhere(
          (a) => a.requestId == sent.id,
        );
        expect((await validator.request(sent.id)).days, 5);
        await validator.approve(waiting.approvalId);
      }
      expect((await employee.request(sent.id)).status, RequestStatus.approved);
      expect((await employee.balances()).single.taken, 5);
      expect(
        (await employee.notifications()).map((n) => n.type),
        contains('REQUEST_APPROVED'),
      );

      final second = await employee.submit(
        leaveTypeId: annual.id,
        start: DateTime(2027, 4, 5),
        end: DateTime(2027, 4, 6),
      );
      final waiting = (await manager.approvals()).singleWhere(
        (a) => a.requestId == second.id,
      );
      await manager.reject(waiting.approvalId, 'Livraison prévue');
      expect(
        (await employee.request(second.id)).status,
        RequestStatus.rejected,
      );

      await employee.cancel(sent.id);
      expect((await employee.request(sent.id)).status, RequestStatus.cancelled);
      expect((await employee.balances()).single.available, 18);

      await expectLater(
        employee.submit(
          leaveTypeId: annual.id,
          start: DateTime(2020, 1, 6),
          end: DateTime(2020, 1, 7),
        ),
        throwsA(isA<ApiException>().having((e) => e.status, 'status', 422)),
      );
    },
    skip: url.isEmpty ? 'API réelle non fournie' : false,
  );
}
