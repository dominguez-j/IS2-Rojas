import {useState} from 'react';
import {StyleSheet, View, Pressable} from 'react-native';

import {
  CustomScroll,
  Icon,
  Text,
  TextField,
  colors,
  spacing,
  radii,
} from '@discordia/design-system';

import type {ServerDetail} from '../../model/ServerModel';

type DeleteServerContentProps = {
  server: ServerDetail;
  isDeleting: boolean;
  onConfirm: () => void;
  testID?: string;
};

export function DeleteServerContent({
  server,
  isDeleting,
  onConfirm,
  testID,
}: DeleteServerContentProps) {
  const [confirmText, setConfirmText] = useState('');
  const canConfirm = confirmText === server.name;

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="settings-delete-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Eliminar servidor
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Esta acción es irreversible. Se eliminará el servidor, todos sus
          canales, roles y mensajes permanentemente.
        </Text>

        {/* Advertencia destacada */}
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
              Esta acción no se puede deshacer. Perderás el servidor, todos sus
              canales, roles, mensajes y miembros permanentemente.
            </Text>
          </View>
        </View>

        {/* Confirmación por texto */}
        <View style={styles.formGroup}>
          <TextField
            label="Escribe el nombre del servidor para confirmar"
            placeholder={`Escribe "${server.name}"`}
            value={confirmText}
            onChangeText={setConfirmText}
            error={
              !canConfirm && confirmText.length > 0
                ? 'El nombre no coincide'
                : undefined
            }
            testID="settings-delete-confirm-input"
          />
        </View>
      </CustomScroll>

      {/* Botones: fuera del scroll para que "Eliminar" quede al alcance aunque
          el teclado tape el campo de confirmación. */}
      <View style={styles.deleteActions}>
        <Pressable
          accessibilityRole="button"
          style={styles.deleteButtonSecondary}
          onPress={() => setConfirmText('')}>
          <Text variant="button" style={styles.deleteButtonSecondaryText}>
            Cancelar
          </Text>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          style={[
            styles.deleteButton,
            !canConfirm && styles.deleteButtonDisabled,
            isDeleting && styles.deleteButtonDisabled,
          ]}
          onPress={canConfirm && !isDeleting ? onConfirm : undefined}
          disabled={!canConfirm || isDeleting}
          testID="settings-confirm-delete">
          <Text variant="button" style={styles.deleteButtonText}>
            {isDeleting ? 'Eliminando…' : 'Eliminar servidor'}
          </Text>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    // Formulario angosto para que se lea bien, alineado al borde de la sección como el resto.
    maxWidth: 640,
    alignSelf: 'flex-start',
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
  formGroup: {
    marginBottom: spacing.md,
    gap: spacing.xs,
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
