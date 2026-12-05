import {StyleSheet, View} from 'react-native';

import {CustomScroll, FormModal, Text, spacing} from '@discordia/design-system';

import type {ServerInvitationRepository} from '../model/ServerInvitationRepository';
import {InvitationGenerator} from './components/InvitationGenerator';

/**
 * Modal de invitar al servidor: solo crea y copia el enlace. La lista de
 * invitaciones activas y su revocación viven en la pestaña de invitaciones de
 * los ajustes del servidor.
 */
export function InviteServerScreen({
  serverId,
  serverName,
  repository,
  buildLink,
  copyToClipboard,
  onClose,
}: {
  serverId: string;
  serverName?: string;
  repository: ServerInvitationRepository;
  buildLink: (token: string) => string;
  copyToClipboard: (text: string) => Promise<void>;
  onClose?: () => void;
}) {
  return (
    <FormModal
      closeLabel="Cerrar invitación al servidor"
      onClose={onClose}
      testID="invite-server-modal">
      <CustomScroll
        testID="invite-server-scroll"
        contentSized
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <View style={styles.content}>
          <Text variant="title">
            {serverName ? `Invitar a ${serverName}` : 'Invitar al servidor'}
          </Text>
          <Text variant="subtitle" style={styles.subtitle}>
            Compartí este enlace para que otras personas se unan al servidor.
          </Text>

          <InvitationGenerator
            serverId={serverId}
            repository={repository}
            buildLink={buildLink}
            copyToClipboard={copyToClipboard}
          />
        </View>
      </CustomScroll>
    </FormModal>
  );
}

const styles = StyleSheet.create({
  scroll: {
    flexShrink: 1,
  },
  scrollContent: {
    flexGrow: 0,
  },
  content: {
    width: '100%',
    gap: spacing.md,
  },
  subtitle: {
    lineHeight: 20,
  },
});
