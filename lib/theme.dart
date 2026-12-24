import 'package:flutter/material.dart';

const ink = Color(0xFF17171C);
const yellow = Color(0xFFFFD02E);

ThemeData peelTheme(Brightness brightness) {
  final dark = brightness == Brightness.dark;
  final text = dark ? const Color(0xFFF4F4F6) : ink;
  final scheme = ColorScheme.fromSeed(seedColor: yellow, brightness: brightness).copyWith(
    primary: yellow,
    onPrimary: ink,
    secondaryContainer: yellow,
    onSecondaryContainer: ink,
    surface: dark ? const Color(0xFF131316) : const Color(0xFFF3F4F6),
    surfaceContainer: dark ? const Color(0xFF1F1F24) : Colors.white,
    surfaceContainerHigh: dark ? const Color(0xFF26262C) : Colors.white,
    onSurface: text,
    onSurfaceVariant: dark ? const Color(0xFFABABB5) : const Color(0xFF5B5C66),
  );
  final base = ThemeData(colorScheme: scheme, scaffoldBackgroundColor: scheme.surface);
  return base.copyWith(
    appBarTheme: AppBarTheme(
      backgroundColor: scheme.surface,
      foregroundColor: text,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleSpacing: 20,
    ),
    textTheme: base.textTheme.copyWith(
      headlineLarge: base.textTheme.headlineLarge!.copyWith(fontWeight: FontWeight.w800, letterSpacing: -1),
      headlineSmall: base.textTheme.headlineSmall!.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.4),
      titleMedium: base.textTheme.titleMedium!.copyWith(fontWeight: FontWeight.w700),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(64, 56),
        textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        minimumSize: const Size(64, 56),
        foregroundColor: text,
        side: BorderSide(color: scheme.outlineVariant),
        textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      ),
    ),
    textButtonTheme: TextButtonThemeData(style: TextButton.styleFrom(foregroundColor: text)),
    snackBarTheme: const SnackBarThemeData(behavior: SnackBarBehavior.floating),
  );
}
