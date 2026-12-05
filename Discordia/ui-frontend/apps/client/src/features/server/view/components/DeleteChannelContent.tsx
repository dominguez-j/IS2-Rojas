import {useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  Icon,
  Text,
  TextField,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import type {Channel} from '../../model/ServerModel';

type DeleteChannelContentProps = {
  channel: Channel;
  isDeleting: boolean;
  onConfirm: () => void;
  testID?: string;
};

/**
 * Pestaña "Eliminar canal": replica el flujo de `DeleteServerContent`
 * (aviso de zona de peligro + confirmación escribiendo el nombre) con los
 * botones fuera del scroll para que queden al alcance con el teclado abierto.
 */
export function DeleteChannelContent({
  channel,
  isDeleting,
  onConfirm,
  testID,
}: DeleteChannelContentProps) {
  const [confirmText, setConfirmText] = useState('');
  // Sin nombre no hay qué confirmar: evita que un canal recién cargado (o mal
  // referenciado) permita borrar con el campo vacío.
  const canConfirm =
    channel.name.length > 0 && confirmText === channel.name && !isDeleting;

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="channel-delete-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Eliminar canal
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Esta acción es irreversible. Se eliminará el canal y todos sus
          mensajes permanentemente.
        </Text>

        <View style={styles.deleteWarning}>
          <View style={styles.warningIconWrapper}>
            <Icon
              name="errorOutline"
              color={colors.textPrimary}
              width={28}
              height={28}
            />
          </View>
          <View style={styles.deleteWarningText}>
            <Text variant="body" style={styles.deleteWarningTitle}>
              ⚠️ Zona de peligro
            </Text>
            <Text variant="body" style={styles.deleteWarningBody}>
              Esta acción no se puede deshacer. El canal &quot;{channel.name}
              &quot; y todo su contenido desaparecerán para siempre.
            </Text>
          </View>
        </View>

        <TextField
          label={`Escribí "${channel.name}" para confirmar`}
          placeholder={`Escribe "${channel.name}"`}
          value={confirmText}
          onChangeText={setConfirmText}
          error={
            confirmText.length > 0 && confirmText !== channel.name
              ? 'El nombre no coincide'
              : undefined
          }
          editable={!isDeleting}
          testID="channel-delete-confirm-input"
        />
      </CustomScroll>

      <View style={styles.deleteActions}>
        <Pressable
          accessibilityRole="button"
          style={styles.deleteButtonSecondary}
          onPress={() => setConfirmText('')}
          disabled={isDeleting}>
          <Text variant="button" style={styles.deleteButtonSecondaryText}>
            Cancelar
          </Text>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          style={[
            styles.deleteButton,
            !canConfirm ? styles.deleteButtonDisabled : null,
          ]}
          onPress={canConfirm ? onConfirm : undefined}
          disabled={!canConfirm}
          testID="delete-channel-button">
          <Text variant="button" style={styles.deleteButtonText}>
            {isDeleting ? 'Eliminando…' : 'Eliminar canal'}
          </Text>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    maxWidth: 640,
    alignSelf: 'center',
    width: '100%',
    padding: spacing.lg,
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    flexGrow: 1,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
  deleteWarning: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: spacing.md,
    padding: spacing.lg,
    backgroundColor: colors.dangerSurface,
    borderWidth: 1,
    borderColor: colors.danger,
    borderRadius: radii.md,
    marginBottom: spacing.xl,
  },
  warningIconWrapper: {
    paddingTop: 2,
  },
  deleteWarningText: {
    flex: 1,
    gap: spacing.xs,
  },
  deleteWarningTitle: {
    color: colors.danger,
    fontWeight: '700',
  },
  deleteWarningBody: {
    color: colors.textPrimary,
    lineHeight: 20,
  },
  deleteActions: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    marginTop: spacing.lg,
    paddingTop: spacing.lg,
    borderTopWidth: 1,
    borderTopColor: colors.divider,
  },
  deleteButtonSecondary: {
    flex: 1,
    paddingVertical: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
    alignItems: 'center',
  },
  deleteButtonSecondaryText: {
    color: colors.textPrimary,
  },
  deleteButton: {
    flex: 1,
    paddingVertical: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.danger,
    alignItems: 'center',
  },
  deleteButtonDisabled: {
    opacity: 0.5,
    backgroundColor: colors.danger,
  },
  deleteButtonText: {
    color: colors.textPrimary,
  },
});
