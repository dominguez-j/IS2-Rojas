import {useEffect} from 'react';
import {ActivityIndicator, StyleSheet, View} from 'react-native';

import {
  DropdownSelect,
  PrimaryButton,
  ReadOnlyField,
  SecondaryButton,
  Text,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';

import {
  EXPIRATION_OPTIONS,
  MAX_USES_OPTIONS,
  describeInvitationLimits,
} from '../../model/ServerInvitation';
import type {ServerInvitationRepository} from '../../model/ServerInvitationRepository';
import {useInviteServerViewModel} from '../../viewmodel/useInviteServerViewModel';

const expirationOptions = EXPIRATION_OPTIONS.map(option => ({
  label: option.label,
  value: String(option.value),
}));

const maxUsesOptions = MAX_USES_OPTIONS.map(option => ({
  label: option.label,
  value: String(option.value),
}));

type InvitationGeneratorProps = {
  serverId: string;
  repository: ServerInvitationRepository;
  buildLink: (token: string) => string;
  copyToClipboard: (text: string) => Promise<void>;
  testID?: string;
};

/**
 * Flujo de crear y copiar el enlace de invitación: contenido del modal
 * `invite-server`. La pestaña de invitaciones de los ajustes abre este mismo
 * modal desde su botón, así que este formulario vive en un solo lugar.
 */
export function InvitationGenerator({
  serverId,
  repository,
  buildLink,
  copyToClipboard,
  testID,
}: InvitationGeneratorProps) {
  const {
    options,
    generatedWith,
    link,
    isGenerating,
    error,
    copied,
    optionsChanged,
    setMaxAgeSeconds,
    setMaxUses,
    regenerate,
    copyLink,
  } = useInviteServerViewModel({
    serverId,
    repository,
    buildLink,
    copyToClipboard,
  });
  const {showToast} = useToast();

  // El error de generar/copiar vive en el view model: se anuncia por toast en
  // vez de un alert inline, y al reintentar el view model lo limpia y vuelve a
  // cambiar la dependencia.
  useEffect(() => {
    if (error) {
      showToast({message: error, testID: 'invite-server-error'});
    }
  }, [error, showToast]);

  return (
    <View style={styles.content} testID={testID}>
      <ReadOnlyField
        label="ENLACE DE INVITACIÓN"
        testID="invite-server-link-field">
        <View style={styles.linkRow}>
          <View style={styles.linkBox}>
            {isGenerating && !link ? (
              <ActivityIndicator
                accessibilityLabel="Generando enlace"
                color={colors.textMuted}
              />
            ) : (
              <Text
                variant="body"
                numberOfLines={1}
                selectable
                style={styles.linkText}
                testID="invite-server-link">
                {link ?? '—'}
              </Text>
            )}
          </View>
          <View style={styles.copyButton}>
            <PrimaryButton
              title={copied ? '¡Copiado!' : 'Copiar'}
              onPress={() => void copyLink()}
              disabled={!link || isGenerating}
              accessibilityLabel="Copiar enlace de invitación"
              testID="invite-server-copy-button"
            />
          </View>
        </View>
      </ReadOnlyField>

      {generatedWith ? (
        <Text
          variant="hint"
          style={styles.limits}
          testID="invite-server-limits">
          {describeInvitationLimits(generatedWith)}
        </Text>
      ) : null}

      <DropdownSelect
        testID="invite-server-expiration"
        label="VENCE DESPUÉS DE"
        placeholder="Elegí cuándo vence"
        value={String(options.maxAgeSeconds)}
        onValueChange={value => setMaxAgeSeconds(Number(value))}
        onBlur={() => {}}
        editable={!isGenerating}
        options={expirationOptions}
      />
      <DropdownSelect
        testID="invite-server-max-uses"
        label="CANTIDAD MÁXIMA DE USOS"
        placeholder="Elegí la cantidad de usos"
        value={String(options.maxUses)}
        onValueChange={value => setMaxUses(Number(value))}
        onBlur={() => {}}
        editable={!isGenerating}
        options={maxUsesOptions}
      />

      <SecondaryButton
        title={
          isGenerating
            ? 'Generando…'
            : link
              ? 'Generar nuevo enlace'
              : 'Crear invitación'
        }
        onPress={() => void regenerate()}
        disabled={isGenerating}
        textColor={optionsChanged ? colors.textPrimary : undefined}
        testID="invite-server-generate-button"
      />
    </View>
  );
}

const styles = StyleSheet.create({
  content: {
    width: '100%',
    gap: spacing.md,
  },
  linkRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  linkBox: {
    flex: 1,
    minHeight: 44,
    justifyContent: 'center',
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.input,
  },
  linkText: {
    color: colors.textPrimary,
  },
  copyButton: {
    minWidth: 112,
  },
  limits: {
    color: colors.textMuted,
  },
});
