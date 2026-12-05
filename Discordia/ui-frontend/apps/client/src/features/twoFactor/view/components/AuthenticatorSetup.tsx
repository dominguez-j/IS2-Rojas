import {Linking, StyleSheet, View} from 'react-native';
import QRCode from 'react-native-qrcode-svg';

import {
  colors,
  radii,
  ReadOnlyField,
  SecondaryButton,
  spacing,
  Text,
} from '@discordia/design-system';

import type {TwoFactorSetup} from '../../model/TwoFactorModel';
import {canOpenAuthenticatorLink} from './authenticatorLink';

// Las apps leen mejor un QR oscuro sobre blanco: no sigue los colores del tema.
const QR_FOREGROUND = '#000000';
const QR_BACKGROUND = '#FFFFFF';

/** Agrupa el secreto de a 4 para que se pueda tipear a mano sin perderse. */
function groupSecret(secret: string) {
  return secret.replace(/(.{4})(?=.)/g, '$1 ');
}

export function AuthenticatorSetup({
  setup,
  onCopySecret,
}: {
  setup: TwoFactorSetup;
  onCopySecret: (secret: string) => void;
}) {
  return (
    <View style={styles.container}>
      <Text variant="body" style={styles.step}>
        1. Escaneá el código con tu app autenticadora (Google Authenticator,
        Authy, etc.).
      </Text>
      <View style={styles.qr} testID="two-factor-qr">
        <QRCode
          value={setup.otpauthUri}
          size={180}
          color={QR_FOREGROUND}
          backgroundColor={QR_BACKGROUND}
          quietZone={spacing.sm}
          ecl="M"
        />
      </View>
      {canOpenAuthenticatorLink ? (
        <SecondaryButton
          title="Abrir en la app autenticadora"
          onPress={() => void Linking.openURL(setup.otpauthUri)}
          testID="two-factor-open-app"
        />
      ) : null}
      <ReadOnlyField
        label="O CARGÁ ESTA CLAVE A MANO"
        testID="two-factor-secret-field">
        <View style={styles.secretRow}>
          <Text
            variant="body"
            selectable
            style={styles.secret}
            testID="two-factor-secret">
            {groupSecret(setup.secret)}
          </Text>
        </View>
      </ReadOnlyField>
      <SecondaryButton
        title="Copiar clave"
        onPress={() => onCopySecret(setup.secret)}
        testID="two-factor-copy-secret"
      />
      <Text variant="body" style={styles.step}>
        2. Ingresá el código de 6 dígitos que te muestra la app.
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.md,
    marginTop: spacing.md,
  },
  step: {
    color: colors.textPrimary,
  },
  qr: {
    alignSelf: 'center',
    padding: spacing.xs,
    borderRadius: radii.md,
    backgroundColor: QR_BACKGROUND,
  },
  secretRow: {
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  secret: {
    color: colors.textPrimary,
    fontFamily: 'monospace',
    letterSpacing: 1,
  },
});
