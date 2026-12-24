import 'package:flutter/material.dart';

import 'home_page.dart';
import 'pack_page.dart';
import 'packs.dart';
import 'theme.dart';

void main() => runApp(const PeelApp());

class PeelApp extends StatefulWidget {
  const PeelApp({super.key});

  @override
  State<PeelApp> createState() => _PeelAppState();
}

class _PeelAppState extends State<PeelApp> {
  final _navigator = GlobalKey<NavigatorState>();
  final _messenger = GlobalKey<ScaffoldMessengerState>();
  late final PackLibrary _library;
  late final AppLifecycleListener _lifecycle;

  @override
  void initState() {
    super.initState();
    _library = PackLibrary(
      onImported: (pack) => _navigator.currentState!.pushAndRemoveUntil(
        MaterialPageRoute<void>(
          builder: (_) => PackPage(library: _library, id: pack.id),
        ),
        (route) => route.isFirst,
      ),
      onImportFailed: (reason) => _messenger.currentState!
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(reason))),
    );
    // A pack can be removed inside WhatsApp while Peel is in the background.
    _lifecycle = AppLifecycleListener(onResume: _library.refresh);
    WidgetsBinding.instance.addPostFrameCallback((_) => _library.start());
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    _library.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'Peel',
    navigatorKey: _navigator,
    scaffoldMessengerKey: _messenger,
    theme: peelTheme(Brightness.light),
    darkTheme: peelTheme(Brightness.dark),
    home: HomePage(library: _library),
  );
}
