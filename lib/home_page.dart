import 'dart:io';

import 'package:flutter/material.dart';

import 'pack_page.dart';
import 'packs.dart';
import 'theme.dart';

/// For another bot, build with --dart-define=BOT_USERNAME=your_bot
const botUsername = String.fromEnvironment('BOT_USERNAME', defaultValue: 'peelstickersbot');

class HomePage extends StatelessWidget {
  const HomePage({super.key, required this.library, this.bot = botUsername});

  final PackLibrary library;
  final String bot;

  Future<void> _openBot(BuildContext context) async {
    final messenger = ScaffoldMessenger.of(context);
    if (!await library.openLink('https://t.me/$bot')) {
      messenger.showSnackBar(const SnackBar(content: Text('No app on this phone can open Telegram links.')));
    }
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
    listenable: library,
    builder: (context, _) {
      final packs = library.packs;
      return Scaffold(
        appBar: AppBar(
          toolbarHeight: 72,
          title: Text('Peel', style: Theme.of(context).textTheme.headlineLarge),
          actions: [
            if (packs != null && packs.isNotEmpty) ...[
              if (bot.isNotEmpty)
                IconButton(
                  onPressed: () => _openBot(context),
                  tooltip: 'Open the Telegram bot',
                  icon: const Icon(Icons.send_rounded),
                ),
              IconButton(
                onPressed: library.pickFile,
                tooltip: 'Import a file',
                icon: const Icon(Icons.file_open_outlined),
              ),
              const SizedBox(width: 8),
            ],
          ],
        ),
        body: switch (packs) {
          null => const SizedBox.shrink(),
          [] => _Empty(onImport: library.pickFile, onOpenBot: bot.isEmpty ? null : () => _openBot(context)),
          _ => ListView.separated(
            padding: EdgeInsets.fromLTRB(20, 8, 20, 24 + MediaQuery.paddingOf(context).bottom),
            itemCount: packs.length,
            separatorBuilder: (_, _) => const SizedBox(height: 12),
            itemBuilder: (context, i) => _PackCard(library: library, pack: packs[i]),
          ),
        },
      );
    },
  );
}

class _PackCard extends StatelessWidget {
  const _PackCard({required this.library, required this.pack});

  final PackLibrary library;
  final Pack pack;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Material(
      color: theme.colorScheme.surfaceContainer,
      borderRadius: BorderRadius.circular(20),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: () => Navigator.of(context).push(
          MaterialPageRoute<void>(
            builder: (_) => PackPage(library: library, id: pack.id),
          ),
        ),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Row(
            children: [
              Image.file(File(pack.tray), width: 60, height: 60, errorBuilder: missingPicture),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(pack.name, style: theme.textTheme.titleMedium, maxLines: 2, overflow: TextOverflow.ellipsis),
                    const SizedBox(height: 2),
                    Text(
                      pack.summary,
                      style: theme.textTheme.bodyMedium!.copyWith(color: theme.colorScheme.onSurfaceVariant),
                    ),
                  ],
                ),
              ),
              if (pack.added) ...[const SizedBox(width: 12), const AddedBadge()],
            ],
          ),
        ),
      ),
    );
  }
}

class AddedBadge extends StatelessWidget {
  const AddedBadge({super.key});

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
    decoration: BoxDecoration(color: yellow, borderRadius: BorderRadius.circular(99)),
    child: const Text(
      'Added',
      style: TextStyle(color: ink, fontSize: 13, fontWeight: FontWeight.w700),
    ),
  );
}

class _Empty extends StatelessWidget {
  const _Empty({required this.onImport, required this.onOpenBot});

  final VoidCallback onImport;
  final VoidCallback? onOpenBot;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    const steps = [
      'Send a sticker to your Telegram bot.',
      'Tap the file it sends back and open it with Peel.',
      'Add the pack to WhatsApp.',
    ];
    return SafeArea(
      child: LayoutBuilder(
        builder: (context, space) => SingleChildScrollView(
          child: ConstrainedBox(
            constraints: BoxConstraints(minHeight: space.maxHeight),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(20, 16, 20, 20),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('Bring your Telegram stickers to WhatsApp', style: theme.textTheme.headlineSmall),
                      const SizedBox(height: 28),
                      for (final (i, step) in steps.indexed)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 20),
                          child: Row(
                            children: [
                              CircleAvatar(
                                radius: 18,
                                backgroundColor: yellow,
                                child: Text(
                                  '${i + 1}',
                                  style: const TextStyle(color: ink, fontWeight: FontWeight.w800, fontSize: 16),
                                ),
                              ),
                              const SizedBox(width: 16),
                              Expanded(child: Text(step, style: theme.textTheme.bodyLarge)),
                            ],
                          ),
                        ),
                    ],
                  ),
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      if (onOpenBot != null) ...[
                        FilledButton(onPressed: onOpenBot, child: const Text('Open bot')),
                        const SizedBox(height: 12),
                      ],
                      OutlinedButton(onPressed: onImport, child: const Text('Import a file')),
                    ],
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
