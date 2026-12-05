import {useEffect} from 'react';
import {
  ActivityIndicator,
  Image,
  Pressable,
  StyleSheet,
  View,
} from 'react-native';

import {
  CustomScroll,
  PrimaryButton,
  SecondaryButton,
  Text,
  TextField,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';
import {EMOJI_NAME_MAX_LENGTH} from '@discordia/contracts';

import {
  EMOJI_NAME_HINT,
  describeEmojiRejection,
} from '../model/ServerEmojiModel';
import type {
  PickEmojiImageResult,
  ServerEmoji,
} from '../model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../model/ServerEmojiRepository';
import {useServerEmojisViewModel} from '../viewmodel/useServerEmojisViewModel';

type EmojisContentProps = {
  serverId: string;
  repository: ServerEmojiRepository;
  pickImage: () => Promise<PickEmojiImageResult>;
  /** Cada cuánto se consulta el resultado de los emojis en proceso (por defecto, 2 s). */
  pollMs?: number;
  testID?: string;
};

/**
 * Solapa "Emojis" de los ajustes del servidor. Cualquier miembro ve el catálogo y la
 * capacidad; la carga y la eliminación solo aparecen con `manage_emojis` (`canManage`).
 */
export function EmojisContent({
  serverId,
  repository,
  pickImage,
  pollMs,
  testID,
}: EmojisContentProps) {
  const vm = useServerEmojisViewModel({
    serverId,
    repository,
    pickImage,
    pollMs,
  });
  const {showToast} = useToast();
  const canManage = vm.catalog?.canManage ?? false;

  useEffect(() => {
    if (vm.error) showToast({message: vm.error, testID: 'emojis-error'});
  }, [vm.error, showToast]);

  useEffect(() => {
    if (vm.success)
      showToast({
        tone: 'success',
        message: vm.success,
        testID: 'emojis-success',
      });
  }, [vm.success, showToast]);

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="settings-emojis-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Emojis
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Los miembros pueden usar estos emojis en los mensajes de este
          servidor. Se aceptan imágenes PNG, WebP o GIF de hasta 5 MB.
        </Text>

        {vm.catalog ? (
          <Text variant="label" testID="emojis-capacity">
            {`${vm.catalog.used} DE ${vm.catalog.capacity} LUGARES USADOS`}
          </Text>
        ) : null}

        {canManage ? (
          <View style={styles.uploadCard} testID="emoji-upload-form">
            <View style={styles.uploadRow}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={
                  vm.file
                    ? 'Cambiar imagen del emoji'
                    : 'Elegir imagen del emoji'
                }
                disabled={vm.isUploading || vm.isFull}
                onPress={() => void vm.chooseImage()}
                style={styles.preview}
                testID="emoji-pick-image">
                {vm.file ? (
                  <Image
                    source={{uri: vm.file.uri}}
                    style={styles.previewImage}
                    resizeMode="contain"
                    accessibilityIgnoresInvertColors
                  />
                ) : (
                  <Text variant="hint">Elegir</Text>
                )}
              </Pressable>
              <View style={styles.nameField}>
                <TextField
                  label="Nombre"
                  placeholder="party_parrot"
                  value={vm.name}
                  onChangeText={vm.setName}
                  hint={EMOJI_NAME_HINT}
                  maxLength={EMOJI_NAME_MAX_LENGTH}
                  editable={!vm.isUploading}
                  testID="emoji-name-input"
                />
              </View>
            </View>
            {vm.isFull ? (
              <Text variant="muted" testID="emojis-full">
                No quedan lugares libres. Eliminá un emoji para cargar otro.
              </Text>
            ) : null}
            <PrimaryButton
              title="Cargar emoji"
              onPress={() => void vm.upload()}
              disabled={vm.isFull || !vm.file || vm.name.trim() === ''}
              loading={vm.isUploading}
              testID="emoji-upload-submit"
            />
          </View>
        ) : null}

        <View style={styles.section}>
          <Text variant="label">EMOJIS DEL SERVIDOR</Text>
          {vm.isLoading ? (
            <ActivityIndicator
              accessibilityLabel="Cargando emojis"
              color={colors.accent}
            />
          ) : vm.loadError ? (
            <Text variant="muted">{vm.loadError}</Text>
          ) : vm.visible.length === 0 ? (
            <Text variant="muted">
              Este servidor todavía no tiene emojis propios.
            </Text>
          ) : (
            vm.visible.map(emoji => (
              <EmojiRow
                key={emoji.id}
                emoji={emoji}
                canManage={canManage}
                confirming={vm.deleteTarget?.id === emoji.id}
                isDeleting={vm.isDeleting && vm.deleteTarget?.id === emoji.id}
                onRequestDelete={() => vm.requestDelete(emoji)}
                onCancelDelete={vm.cancelDelete}
                onConfirmDelete={() => void vm.confirmDelete()}
              />
            ))
          )}
        </View>
      </CustomScroll>
    </View>
  );
}

type EmojiRowProps = {
  emoji: ServerEmoji;
  canManage: boolean;
  confirming: boolean;
  isDeleting: boolean;
  onRequestDelete: () => void;
  onCancelDelete: () => void;
  onConfirmDelete: () => void;
};

/**
 * La eliminación se confirma en la misma fila: `Alert.alert` es un no-op en
 * react-native-web (mismo criterio que el borrado de roles).
 */
function EmojiRow({
  emoji,
  canManage,
  confirming,
  isDeleting,
  onRequestDelete,
  onCancelDelete,
  onConfirmDelete,
}: EmojiRowProps) {
  return (
    <View style={styles.row} testID={`emoji-row-${emoji.name}`}>
      {emoji.imageUrl ? (
        <Image
          source={{uri: emoji.imageUrl}}
          style={styles.rowImage}
          resizeMode="contain"
          accessibilityLabel={`Emoji :${emoji.name}:`}
        />
      ) : emoji.status === 'PENDING' ? (
        <ActivityIndicator style={styles.rowImage} color={colors.accent} />
      ) : (
        <View style={styles.rowImage} />
      )}
      <View style={styles.rowName}>
        <Text variant="body" numberOfLines={1}>
          {`:${emoji.name}:`}
        </Text>
        {emoji.status === 'PENDING' ? (
          <Text variant="hint" testID={`emoji-pending-${emoji.name}`}>
            Procesando…
          </Text>
        ) : emoji.status === 'REJECTED' ? (
          <Text
            variant="hint"
            style={styles.rejected}
            testID={`emoji-rejected-${emoji.name}`}>
            {`Rechazado: ${describeEmojiRejection(emoji.rejectionReason)}`}
          </Text>
        ) : null}
      </View>
      {canManage && emoji.available ? (
        confirming ? (
          <View style={styles.rowActions}>
            <SecondaryButton
              compact
              title="Cancelar"
              onPress={onCancelDelete}
              disabled={isDeleting}
              testID={`emoji-delete-cancel-${emoji.name}`}
            />
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`Confirmar eliminación de :${emoji.name}:`}
              disabled={isDeleting}
              onPress={onConfirmDelete}
              style={styles.deleteButton}
              testID={`emoji-delete-confirm-${emoji.name}`}>
              {isDeleting ? (
                <ActivityIndicator color={colors.danger} />
              ) : (
                <Text variant="button" style={styles.deleteText}>
                  Eliminar
                </Text>
              )}
            </Pressable>
          </View>
        ) : (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Eliminar :${emoji.name}:`}
            onPress={onRequestDelete}
            style={styles.deleteButton}
            testID={`emoji-delete-${emoji.name}`}>
            <Text variant="button" style={styles.deleteText}>
              Eliminar
            </Text>
          </Pressable>
        )
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    width: '100%',
    padding: spacing.lg,
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    flexGrow: 1,
    gap: spacing.md,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    lineHeight: 20,
  },
  uploadCard: {
    gap: spacing.md,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
  },
  uploadRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'flex-start',
    gap: spacing.md,
  },
  preview: {
    width: 72,
    height: 72,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
    borderStyle: 'dashed',
    borderColor: colors.divider,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  previewImage: {
    width: 48,
    height: 48,
  },
  nameField: {
    flexGrow: 1,
    flexShrink: 1,
    minWidth: 200,
  },
  section: {
    gap: spacing.sm,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
  },
  rowImage: {
    width: 32,
    height: 32,
  },
  rowName: {
    flex: 1,
    minWidth: 0,
  },
  rowActions: {
    flexDirection: 'row',
    gap: spacing.sm,
  },
  deleteButton: {
    minWidth: 90,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  deleteText: {
    color: colors.danger,
  },
  rejected: {
    color: colors.danger,
  },
});
