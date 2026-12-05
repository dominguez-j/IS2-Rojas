import {Image, StyleSheet, useWindowDimensions} from 'react-native';
import type {StyleProp, TextStyle} from 'react-native';

import {Text, colors, fontWeights, radii} from '@discordia/design-system';

import type {MessageMention} from '../../server/model/ServerModel';
import {splitMessageEmojis} from '../model/ServerEmojiModel';
import {inlineEmojiAlign} from './inlineEmojiAlign';
import type {MessageSegment, ServerEmoji} from '../model/ServerEmojiModel';

type MessageTextProps = {
  text: string;
  emojis: readonly ServerEmoji[];
  mentions?: readonly MessageMention[];
  /** Alias visible por username; el token persistido sigue siendo el username. */
  mentionAliases?: Readonly<Record<string, string>>;
  style?: StyleProp<TextStyle>;
};

/**
 * Texto de un mensaje con los emojis personalizados como imagen en línea. Un token que no
 * se resuelve (catálogo sin cargar o emoji de otro servidor) se muestra como `:nombre:`.
 *
 * La imagen escala con `fontScale` (tamaño de letra del sistema): sin eso, al agrandar la
 * letra el texto crece y el emoji queda chico al lado. Un mensaje que es solo emojis (hasta
 * `JUMBO_MAX`) los muestra grandes, como reacción visual en lugar de texto.
 */
export function MessageText({
  text,
  emojis,
  mentions = [],
  mentionAliases,
  style,
}: MessageTextProps) {
  const {fontScale} = useWindowDimensions();
  const segments = splitMessageEmojis(text, emojis, mentions);
  const emojiSize =
    (isJumbo(segments) ? JUMBO_EMOJI_SIZE : EMOJI_SIZE) * fontScale;
  return (
    <Text variant="body" style={style} numberOfLines={0}>
      {segments.map((segment, index) =>
        segment.kind === 'text' ? (
          segment.text
        ) : segment.kind === 'mention' ? (
          <Text
            key={index}
            style={[
              styles.mention,
              segment.mention.self && styles.selfMention,
            ]}>
            {`@${
              segment.mention.kind === 'user'
                ? (mentionAliases?.[segment.mention.target.toLowerCase()] ??
                  segment.mention.target)
                : segment.mention.target
            }`}
          </Text>
        ) : segment.emoji?.imageUrl ? (
          <Image
            key={index}
            source={{uri: segment.emoji.imageUrl}}
            style={[
              {width: emojiSize, height: emojiSize, marginHorizontal: 2},
              inlineEmojiAlign(emojiSize),
            ]}
            resizeMode="contain"
            accessibilityLabel={`:${segment.name}:`}
          />
        ) : (
          `:${segment.name}:`
        ),
      )}
    </Text>
  );
}

const styles = StyleSheet.create({
  mention: {
    color: colors.accent,
    fontWeight: fontWeights.medium,
  },
  selfMention: {
    color: colors.danger,
    backgroundColor: colors.dangerSurface,
    borderRadius: radii.sm,
    paddingHorizontal: 2,
  },
});

const EMOJI_SIZE = 28;
const JUMBO_EMOJI_SIZE = 48;
const JUMBO_MAX = 10;

function isJumbo(segments: readonly MessageSegment[]): boolean {
  const emojiCount = segments.filter(
    segment => segment.kind === 'emoji',
  ).length;
  return (
    emojiCount > 0 &&
    emojiCount <= JUMBO_MAX &&
    segments.every(segment =>
      segment.kind === 'text'
        ? segment.text.trim() === ''
        : segment.kind === 'emoji' && Boolean(segment.emoji?.imageUrl),
    )
  );
}
