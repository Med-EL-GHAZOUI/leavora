import 'package:flutter/material.dart';

import '../session.dart';
import '../theme.dart';
import '../widgets.dart';

class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: C.navy,
    body: SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          children: [
            Expanded(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Spacer(),
                  const Logo(size: 140, stem: Colors.white),
                  const SizedBox(height: 24),
                  Text('Leavora', style: ts(34, w8, Colors.white)),
                  const SizedBox(height: 16),
                  Text(
                    'Vos congés, en toute clarté.',
                    style: ts(14, FontWeight.w600, C.lilac),
                  ),
                  const Spacer(),
                ],
              ),
            ),
            FilledButton(
              style: FilledButton.styleFrom(
                backgroundColor: C.cyan,
                foregroundColor: C.navy,
              ),
              onPressed: () => Navigator.of(
                context,
              ).push(MaterialPageRoute(builder: (_) => const LoginScreen())),
              child: const Text('Commencer'),
            ),
          ],
        ),
      ),
    ),
  );
}

class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key});

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _form = GlobalKey<FormState>();
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _hidden = true;

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _login() async {
    if (!_form.currentState!.validate()) return;
    await SessionScope.of(context).login(_email.text.trim(), _password.text);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: Colors.white,
    body: SafeArea(
      child: Form(
        key: _form,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 56, 20, 24),
          children: [
            const Align(alignment: Alignment.centerLeft, child: Logo(size: 56)),
            const SizedBox(height: 20),
            Text('Bon retour', style: ts(28, w8)),
            const SizedBox(height: 8),
            Text(
              'Connectez-vous à votre espace entreprise.',
              style: ts(14, FontWeight.w600, C.muted),
            ),
            const SizedBox(height: 28),
            Text('Adresse e-mail professionnelle', style: ts(13, w8)),
            const SizedBox(height: 8),
            TextFormField(
              key: const Key('email'),
              controller: _email,
              keyboardType: TextInputType.emailAddress,
              autofillHints: const [AutofillHints.username],
              decoration: const InputDecoration(
                prefixIcon: Icon(Icons.mail_outline),
                hintText: 'prenom.nom@entreprise.ma',
              ),
              validator: (v) => (v ?? '').trim().contains('@')
                  ? null
                  : 'Saisissez votre adresse e-mail',
            ),
            const SizedBox(height: 16),
            Text('Mot de passe', style: ts(13, w8)),
            const SizedBox(height: 8),
            TextFormField(
              key: const Key('password'),
              controller: _password,
              obscureText: _hidden,
              autofillHints: const [AutofillHints.password],
              decoration: InputDecoration(
                prefixIcon: const Icon(Icons.lock_outline),
                hintText: 'Votre mot de passe',
                suffixIcon: IconButton(
                  tooltip: _hidden ? 'Afficher' : 'Masquer',
                  icon: Icon(
                    _hidden
                        ? Icons.visibility_outlined
                        : Icons.visibility_off_outlined,
                  ),
                  onPressed: () => setState(() => _hidden = !_hidden),
                ),
              ),
              validator: (v) =>
                  (v ?? '').isEmpty ? 'Saisissez votre mot de passe' : null,
            ),
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(
                onPressed: () => Navigator.of(context).push(
                  MaterialPageRoute(
                    builder: (_) => const ForgotPasswordScreen(),
                  ),
                ),
                child: const Text('Mot de passe oublié ?'),
              ),
            ),
            const SizedBox(height: 12),
            ActionButton('Se connecter', onPressed: _login),
            const SizedBox(height: 20),
            Text(
              'Pas de compte ? Demandez une invitation à votre service RH.',
              textAlign: TextAlign.center,
              style: ts(12, FontWeight.w600, C.muted),
            ),
          ],
        ),
      ),
    ),
  );
}

/// L'API n'a pas encore de réinitialisation : l'écran le dit au lieu de simuler.
class ForgotPasswordScreen extends StatelessWidget {
  const ForgotPasswordScreen({super.key});

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: Colors.white,
    body: SafeArea(
      child: ListView(
        padding: const EdgeInsets.fromLTRB(20, 16, 20, 24),
        children: [
          Align(
            alignment: Alignment.centerLeft,
            child: CircleButton(
              Icons.arrow_back,
              label: 'Retour',
              onTap: () => Navigator.of(context).pop(),
            ),
          ),
          const SizedBox(height: 40),
          const Align(
            alignment: Alignment.centerLeft,
            child: IconTile(Icons.lock_outline),
          ),
          const SizedBox(height: 20),
          Text('Mot de passe oublié ?', style: ts(24, w8)),
          const SizedBox(height: 12),
          Text(
            'La réinitialisation par e-mail n’est pas encore disponible. '
            'Contactez votre service RH pour obtenir un nouveau mot de passe.',
            style: ts(14, FontWeight.w600, C.muted),
          ),
          const SizedBox(height: 28),
          FilledButton(
            onPressed: () => Navigator.of(context).pop(),
            child: const Text('Retour'),
          ),
        ],
      ),
    ),
  );
}
