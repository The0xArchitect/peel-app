import 'package:flutter/foundation.dart';
import 'package:flutter/painting.dart';
import 'package:flutter/services.dart';

class Sticker {
  const Sticker({required this.path, required this.emoji});
  final String path;
  final String emoji;
}

class Pack {
  const Pack({
    required this.id,
    required this.name,
    required this.animated,
    required this.tray,
    required this.stickers,
    required this.added,
  });

  factory Pack.fromMap(Map<Object?, Object?> map) => Pack(
    id: map['id']! as String,
    name: map['name']! as String,
    animated: map['animated']! as bool,
    tray: map['tray']! as String,
    added: map['added']! as bool,
    stickers: [
      for (final sticker in (map['stickers']! as List).cast<Map<Object?, Object?>>())
        Sticker(path: sticker['path']! as String, emoji: sticker['emoji']! as String),
    ],
  );

  final String id;
  final String name;
  final bool animated;
  final String tray;
  final List<Sticker> stickers;

  /// Already in every WhatsApp app on this phone.
  final bool added;

  String get summary => '${stickers.length} ${animated ? 'animated' : 'static'} stickers';
}

enum AddStatus { added, cancelled, rejected, missing }

/// The packs on this phone. The Android side stores them; this mirrors it for the UI.
class PackLibrary extends ChangeNotifier {
  PackLibrary({this.onImported, this.onImportFailed}) {
    _channel.setMethodCallHandler((call) async {
      switch (call.method) {
        case 'imported':
          // A re-imported pack keeps its file paths, so forget the old pictures.
          PaintingBinding.instance.imageCache
            ..clear()
            ..clearLiveImages();
          await refresh();
          final pack = find(call.arguments as String);
          if (pack != null) onImported?.call(pack);
        case 'importFailed':
          onImportFailed?.call(call.arguments as String);
      }
    });
  }

  static const _channel = MethodChannel('app.peel.stickers/native');

  void Function(Pack pack)? onImported;
  void Function(String reason)? onImportFailed;

  /// Null until first loaded.
  List<Pack>? packs;

  Pack? find(String id) => packs?.where((pack) => pack.id == id).firstOrNull;

  Future<void> start() async {
    await refresh();
    await _channel.invokeMethod<void>('ready');
  }

  Future<void> refresh() async {
    final found = await _channel.invokeListMethod<Map<Object?, Object?>>('list');
    packs = [for (final map in found!) Pack.fromMap(map)];
    notifyListeners();
  }

  Future<void> pickFile() => _channel.invokeMethod('pick');

  Future<bool> openLink(String url) async => await _channel.invokeMethod<bool>('openLink', url) ?? false;

  Future<void> delete(Pack pack) async {
    await _channel.invokeMethod<void>('delete', pack.id);
    await refresh();
  }

  /// The reason is WhatsApp's own wording and only comes with [AddStatus.rejected].
  Future<(AddStatus, String?)> addToWhatsApp(Pack pack) async {
    final result = await _channel.invokeMapMethod<String, Object?>('add', pack.id);
    await refresh();
    return (AddStatus.values.byName(result!['status']! as String), result['reason'] as String?);
  }
}
