import 'package:flutter/material.dart';

import '../theme.dart';
import '../widgets.dart';
import 'calendar.dart';
import 'home.dart';
import 'new_request.dart';
import 'profile.dart';
import 'requests.dart';

/// Les quatre onglets et le bouton central « Nouvelle demande ».
class Shell extends StatefulWidget {
  const Shell({super.key});

  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> {
  int _tab = 0;

  void _go(int tab) => setState(() => _tab = tab);

  @override
  Widget build(BuildContext context) => Scaffold(
    body: SafeArea(
      child: IndexedStack(
        index: _tab,
        children: [
          HomeScreen(onShowRequests: () => _go(1)),
          const RequestsScreen(),
          const CalendarScreen(),
          const ProfileScreen(),
        ],
      ),
    ),
    bottomNavigationBar: Container(
      decoration: const BoxDecoration(
        color: Colors.white,
        border: Border(top: BorderSide(color: C.line)),
      ),
      child: SafeArea(
        child: SizedBox(
          height: 68,
          child: Row(
            children: [
              _item(0, Icons.home_outlined, 'Accueil'),
              _item(1, Icons.receipt_long_outlined, 'Demandes'),
              Expanded(
                child: Center(
                  child: FloatingActionButton(
                    heroTag: 'new',
                    tooltip: 'Nouvelle demande',
                    shape: const CircleBorder(),
                    backgroundColor: C.navy,
                    foregroundColor: C.cyan,
                    onPressed: () => Navigator.of(context).push(
                      MaterialPageRoute(
                        builder: (_) => const NewRequestScreen(),
                      ),
                    ),
                    child: const Icon(Icons.add, size: 28),
                  ),
                ),
              ),
              _item(2, Icons.calendar_today_outlined, 'Calendrier'),
              _item(3, Icons.person_outline, 'Profil'),
            ],
          ),
        ),
      ),
    ),
  );

  Widget _item(int tab, IconData icon, String label) {
    final selected = _tab == tab;
    final color = selected ? C.navy : C.muted;
    return Expanded(
      child: InkWell(
        onTap: () => _go(tab),
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(icon, size: 22, color: color),
            const SizedBox(height: 4),
            Text(label, style: ts(11, selected ? w8 : FontWeight.w600, color)),
          ],
        ),
      ),
    );
  }
}
