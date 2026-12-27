import 'package:flutter/material.dart';

/// Couleurs relevées dans les maquettes.
abstract final class C {
  static const navy = Color(0xFF020935);
  static const navySoft = Color(0xFF161F52);
  static const muted = Color(0xFF545D73);
  static const line = Color(0xFFE4EAF2);
  static const link = Color(0xFF0A5C8A);
  static const cyan = Color(0xFF0DE4F5);
  static const blue = Color(0xFF29ABE2);
  static const lilac = Color(0xFFB9C6EA);
  static const background = Color(0xFFF5F8FB);
  static const tint = Color(0xFFE8F6FD);
  static const tintLine = Color(0xFFBFE4F6);
  static const avatar = Color(0xFFDDF3FC);
  static const track = Color(0xFFDCE7F2);
  static const grey = Color(0xFFEEF2F7);
  static const amber = Color(0xFF7A4B00);
  static const amberBg = Color(0xFFFFF3D6);
  static const amberBar = Color(0xFFF2B438);
  static const green = Color(0xFF0E6B3F);
  static const greenBg = Color(0xFFE3F5EA);
  static const red = Color(0xFFA8231B);
  static const redBg = Color(0xFFFDE9E7);
}

ThemeData leavoraTheme({String? fontFamily}) {
  OutlineInputBorder border(Color color) => OutlineInputBorder(
    borderRadius: BorderRadius.circular(14),
    borderSide: BorderSide(color: color),
  );
  final shape = RoundedRectangleBorder(borderRadius: BorderRadius.circular(16));
  final text = TextStyle(
    fontFamily: fontFamily,
    fontWeight: FontWeight.w800,
    fontSize: 15,
  );
  return ThemeData(
    useMaterial3: true,
    fontFamily: fontFamily,
    colorScheme: ColorScheme.fromSeed(
      seedColor: C.navy,
    ).copyWith(primary: C.navy, surface: Colors.white, error: C.red),
    scaffoldBackgroundColor: C.background,
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        backgroundColor: C.navy,
        foregroundColor: Colors.white,
        minimumSize: const Size.fromHeight(54),
        textStyle: text,
        shape: shape,
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        foregroundColor: C.red,
        side: const BorderSide(color: C.red),
        minimumSize: const Size.fromHeight(50),
        textStyle: text,
        shape: shape,
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(foregroundColor: C.link),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: Colors.white,
      hintStyle: const TextStyle(color: C.muted, fontSize: 14),
      enabledBorder: border(C.line),
      focusedBorder: border(C.navy),
      errorBorder: border(C.red),
      focusedErrorBorder: border(C.red),
    ),
  );
}
