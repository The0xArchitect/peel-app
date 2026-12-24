import 'dart:io';

import 'package:flutter/material.dart';

import 'home_page.dart';
import 'packs.dart';

Widget missingPicture(BuildContext context, Object error, StackTrace? stack) =>
    const Center(child: Icon(Icons.broken_image_outlined));

class PackPage extends StatefulWidget {
  const PackPage({super.key, required this.library, required this.id});

  final PackLibrary library;
  final String id;

  @override
  State<PackPage> createState() => _PackPageState();
}

class _PackPageState extends State<PackPage> {
  bool _adding = false;

  Future<void> _add(Pack pack) async {
    setState(() => _adding = true);
    final (status, reason) = await widget.library.addToWhatsApp(pack);
    if (!mounted) return;
    setState(() => _adding = false);
    switch (status) {
      case AddStatus.added:
        _say('Added. Find it in WhatsApp’s sticker tab.');
      case AddStatus.cancelled:
        break;
      case AddStatus.missing:
        _say('WhatsApp isn’t installed on this phone, or it needs an update.');
      case AddStatus.rejected:
        await showDialog<void>(
          context: context,
          builder: (context) => AlertDialog(
            title: const Text('WhatsApp refused this pack'),
            content: SelectableText('It gave this reason:\n\n$reason'),
            actions: [TextButton(onPressed: () => Navigator.pop(context), child: const Text('Close'))],
          ),
        );
    }
  }

  void _say(String text) => ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(text)));

  Future<void> _delete(Pack pack) async {
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Delete this pack?'),
        content: Text(
          pack.added
              ? 'WhatsApp reads “${pack.name}” from Peel, so it will probably disappear there too.'
              : '“${pack.name}” will be removed from Peel. You can import the file again later.',
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(context, true), child: const Text('Delete')),
        ],
      ),
    );
    if (sure != true || !mounted) return;
    Navigator.pop(context);
    await widget.library.delete(pack);
  }

  void _show(Sticker sticker) => showDialog<void>(
    context: context,
    builder: (context) => GestureDetector(
      onTap: () => Navigator.pop(context),
      child: Center(
        child: Image.file(
          File(sticker.path),
          width: 300,
          height: 300,
          semanticLabel: 'Sticker ${sticker.emoji}',
          errorBuilder: missingPicture,
        ),
      ),
    ),
  );

  @override
  Widget build(BuildContext context) => ListenableBuilder(
    listenable: widget.library,
    builder: (context, _) {
      final pack = widget.library.find(widget.id);
      if (pack == null) return const Scaffold();
      final theme = Theme.of(context);
      return Scaffold(
        appBar: AppBar(
          actions: [
            IconButton(
              onPressed: () => _delete(pack),
              tooltip: 'Delete pack',
              icon: const Icon(Icons.delete_outline_rounded),
            ),
            const SizedBox(width: 8),
          ],
        ),
        body: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
              sliver: SliverToBoxAdapter(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(pack.name, style: theme.textTheme.headlineSmall),
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 10,
                      runSpacing: 6,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        Text(
                          pack.summary,
                          style: theme.textTheme.bodyLarge!.copyWith(color: theme.colorScheme.onSurfaceVariant),
                        ),
                        if (pack.added) const AddedBadge(),
                      ],
                    ),
                  ],
                ),
              ),
            ),
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
              sliver: DecoratedSliver(
                decoration: BoxDecoration(
                  color: theme.colorScheme.surfaceContainer,
                  borderRadius: BorderRadius.circular(24),
                ),
                sliver: SliverPadding(
                  padding: const EdgeInsets.all(12),
                  sliver: SliverGrid.builder(
                    gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
                      maxCrossAxisExtent: 130,
                      mainAxisSpacing: 8,
                      crossAxisSpacing: 8,
                    ),
                    itemCount: pack.stickers.length,
                    itemBuilder: (context, i) => _Tile(sticker: pack.stickers[i], onTap: _show),
                  ),
                ),
              ),
            ),
          ],
        ),
        bottomNavigationBar: SafeArea(
          minimum: const EdgeInsets.fromLTRB(16, 8, 16, 16),
          child: pack.added
              ? OutlinedButton(onPressed: _adding ? null : () => _add(pack), child: const Text('Add again'))
              : FilledButton(onPressed: _adding ? null : () => _add(pack), child: const Text('Add to WhatsApp')),
        ),
      );
    },
  );
}

class _Tile extends StatelessWidget {
  const _Tile({required this.sticker, required this.onTap});

  final Sticker sticker;
  final void Function(Sticker) onTap;

  @override
  Widget build(BuildContext context) => InkWell(
    onTap: () => onTap(sticker),
    borderRadius: BorderRadius.circular(16),
    child: Padding(
      padding: const EdgeInsets.all(6),
      child: Image.file(
        File(sticker.path),
        // Decoded at tile size: 30 animations at full size would use a lot of memory.
        cacheWidth: (120 * MediaQuery.devicePixelRatioOf(context)).round(),
        semanticLabel: 'Sticker ${sticker.emoji}',
        errorBuilder: missingPicture,
      ),
    ),
  );
}
