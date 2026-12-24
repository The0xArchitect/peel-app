import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:peel/home_page.dart';
import 'package:peel/main.dart';
import 'package:peel/packs.dart';

const channel = MethodChannel('app.peel.stickers/native');

Map<String, Object> pack(String id, {bool added = false}) => {
  'id': id,
  'name': 'Pack $id',
  'publisher': 'Peel',
  'animated': true,
  'tray': '/none/tray.png',
  'added': added,
  'stickers': [
    for (var i = 0; i < 3; i++) {'path': '/none/$i.webp', 'emoji': '😀'},
  ],
};

void main() {
  late List<Map<String, Object>> stored;
  late List<MethodCall> calls;
  Object? addResult;

  setUp(() {
    stored = [];
    calls = [];
    addResult = {'status': 'added'};
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      switch (call.method) {
        case 'list':
          return stored;
        case 'delete':
          stored.removeWhere((p) => p['id'] == call.arguments);
        case 'add':
          if (addResult case {'status': 'added'}) {
            stored = [for (final p in stored) pack(p['id']! as String, added: true)];
          }
          return addResult;
        case 'openLink':
          return true;
      }
      return null;
    });
  });

  Future<void> fromAndroid(WidgetTester tester, String method, Object argument) async {
    unawaited(
      tester.binding.defaultBinaryMessenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall(method, argument)),
        (_) {},
      ),
    );
    await tester.pumpAndSettle();
  }

  testWidgets('starts with instructions, then opens a pack as it arrives', (tester) async {
    await tester.pumpWidget(const PeelApp());
    await tester.pumpAndSettle();
    expect(find.textContaining('Bring your Telegram stickers'), findsOneWidget);
    expect(calls.map((c) => c.method), containsAllInOrder(['list', 'ready']));

    await tester.tap(find.text('Import a file'));
    expect(calls.last.method, 'pick');

    stored = [pack('a')];
    await fromAndroid(tester, 'imported', 'a');
    expect(find.text('Pack a'), findsOneWidget);
    expect(find.text('3 animated stickers'), findsOneWidget);
    expect(find.text('Add to WhatsApp'), findsOneWidget);
  });

  testWidgets('a file that fails to import says why', (tester) async {
    await tester.pumpWidget(const PeelApp());
    await tester.pumpAndSettle();
    await fromAndroid(tester, 'importFailed', 'It was damaged.');
    expect(find.text('It was damaged.'), findsOneWidget);
  });

  testWidgets('adding marks the pack as added', (tester) async {
    stored = [pack('a')];
    await tester.pumpWidget(const PeelApp());
    await tester.pumpAndSettle();
    await tester.tap(find.text('Pack a'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Add to WhatsApp'));
    await tester.pumpAndSettle();
    expect(find.text('Added'), findsOneWidget);
    expect(find.text('Add again'), findsOneWidget);
    expect(find.textContaining('sticker tab'), findsOneWidget);
  });

  testWidgets('shows the reason when WhatsApp refuses, and says when it is missing', (tester) async {
    stored = [pack('a')];
    await tester.pumpWidget(const PeelApp());
    await tester.pumpAndSettle();
    await tester.tap(find.text('Pack a'));
    await tester.pumpAndSettle();
    addResult = {'status': 'rejected', 'reason': 'sticker too big'};
    await tester.tap(find.text('Add to WhatsApp'));
    await tester.pumpAndSettle();
    expect(find.textContaining('sticker too big'), findsOneWidget);
    await tester.tap(find.text('Close'));
    await tester.pumpAndSettle();
    addResult = {'status': 'missing'};
    await tester.tap(find.text('Add to WhatsApp'));
    await tester.pumpAndSettle();
    expect(find.textContaining('isn’t installed'), findsOneWidget);
  });

  testWidgets('deleting asks first', (tester) async {
    stored = [pack('a'), pack('b')];
    await tester.pumpWidget(const PeelApp());
    await tester.pumpAndSettle();
    await tester.tap(find.text('Pack a'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Delete pack'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(stored, hasLength(2));
    await tester.tap(find.byTooltip('Delete pack'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Delete'));
    await tester.pumpAndSettle();
    expect(find.text('Pack a'), findsNothing);
    expect(find.text('Pack b'), findsOneWidget);
  });

  testWidgets('the bot button appears when a bot is configured', (tester) async {
    final library = PackLibrary();
    await library.refresh();
    await tester.pumpWidget(
      MaterialApp(
        home: HomePage(library: library, bot: 'my_bot'),
      ),
    );
    await tester.tap(find.text('Open bot'));
    expect(calls.last.arguments, 'https://t.me/my_bot');
  });

  testWidgets('fits a small screen with large text', (tester) async {
    tester.view.physicalSize = const Size(320, 480);
    tester.view.devicePixelRatio = 1;
    tester.platformDispatcher.textScaleFactorTestValue = 2;
    addTearDown(tester.view.reset);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await tester.pumpWidget(const PeelApp());
    await tester.pumpAndSettle();
    stored = [pack('a', added: true)];
    await fromAndroid(tester, 'imported', 'a');
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });
}
