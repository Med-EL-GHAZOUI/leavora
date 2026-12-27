import 'package:flutter/material.dart';

import '../session.dart';
import '../theme.dart';
import '../widgets.dart';
import 'auth.dart';
import 'balances.dart';
import 'team.dart';

class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final session = SessionScope.of(context);
    void open(Widget screen) =>
        Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 16, 20, 32),
      children: [
        const Header('Mon profil'),
        const SizedBox(height: 16),
        Center(
          child: Avatar(
            session.initials,
            size: 84,
            background: C.navy,
            color: C.cyan,
          ),
        ),
        const SizedBox(height: 10),
        Text(
          session.displayName,
          textAlign: TextAlign.center,
          style: ts(20, w8),
        ),
        Text(
          session.roleLabel,
          textAlign: TextAlign.center,
          style: ts(13, FontWeight.w600, C.muted),
        ),
        const SizedBox(height: 16),
        PanelList(
          children: [
            _row(Icons.mail_outline, 'E-mail', value: session.email),
            _row(
              Icons.wb_sunny_outlined,
              'Mes soldes',
              onTap: () => open(const BalancesScreen()),
            ),
          ],
        ),
        const SizedBox(height: 12),
        PanelList(
          children: [
            _row(
              Icons.lock_outline,
              'Mot de passe',
              onTap: () => open(const ForgotPasswordScreen()),
            ),
            _row(Icons.language, 'Langue', value: 'Français'),
            _row(Icons.dark_mode_outlined, 'Apparence', value: 'Clair'),
            if (session.isValidator)
              _row(
                Icons.receipt_long_outlined,
                'Espace manager',
                onTap: () => open(const TeamScreen()),
              ),
          ],
        ),
        const SizedBox(height: 16),
        OutlinedButton.icon(
          onPressed: session.logout,
          icon: const Icon(Icons.logout, size: 18),
          label: const Text('Se déconnecter'),
        ),
      ],
    );
  }

  Widget _row(
    IconData icon,
    String label, {
    String? value,
    VoidCallback? onTap,
  }) => ListTile(
    onTap: onTap,
    leading: Icon(icon, size: 20, color: C.link),
    title: Text(label, style: ts(13, w8)),
    trailing: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (value != null) Text(value, style: ts(12, FontWeight.w600, C.muted)),
        if (onTap != null)
          const Icon(Icons.chevron_right, size: 18, color: C.muted),
      ],
    ),
  );
}
