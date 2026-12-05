import type {ReactNode} from 'react';
import {
  Platform,
  ScrollView,
  StyleSheet,
  TouchableOpacity,
  View,
} from 'react-native';

import {spacing} from '../../tokens';
import {Brand} from '../Brand';
import {Card} from '../Card';
import {Divider} from '../Divider';
import {Screen} from '../Screen';
import {Text} from '../Text';

export type AuthScreenLayoutProps = {
  title: string;
  subtitle: string;
  children?: ReactNode;
  footerText?: string;
  footerLinkText?: string;
  onFooterLinkPress?: () => void;
  extraFooter?: ReactNode;
  brandAccessibilityLabel?: string;
  /** Al tocar la marca (p. ej. volver a la welcome). Sin esto, la marca no es tocable. */
  onBrandPress?: () => void;
};

export function AuthScreenLayout({
  title,
  subtitle,
  children,
  footerText,
  footerLinkText,
  onFooterLinkPress,
  extraFooter,
  brandAccessibilityLabel,
  onBrandPress,
}: AuthScreenLayoutProps) {
  return (
    <Screen>
      <ScrollView
        contentContainerStyle={styles.scrollContent}
        automaticallyAdjustKeyboardInsets={Platform.OS === 'ios'}
        keyboardShouldPersistTaps="handled">
        <View style={styles.formWrapper}>
          <Brand
            accessibilityLabel={brandAccessibilityLabel}
            onPress={onBrandPress}
          />

          <Card>
            <Text variant="title">{title}</Text>
            <Text variant="subtitle" style={styles.subtitle}>
              {subtitle}
            </Text>

            {children}

            {footerLinkText ? (
              <>
                <Divider />
                <View style={styles.footerRow}>
                  <Text variant="muted">{footerText}</Text>
                  <TouchableOpacity
                    accessibilityRole="button"
                    accessibilityLabel={footerLinkText}
                    onPress={onFooterLinkPress}>
                    <Text variant="link">{footerLinkText}</Text>
                  </TouchableOpacity>
                </View>
              </>
            ) : null}
          </Card>

          {extraFooter}
        </View>
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create({
  scrollContent: {
    flexGrow: 1,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.lg,
  },
  formWrapper: {
    width: '100%',
    maxWidth: 420,
    gap: spacing.lg,
  },
  subtitle: {
    marginBottom: spacing.md,
  },
  footerRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    alignItems: 'center',
    marginTop: spacing.md,
  },
});
