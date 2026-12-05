import {useState} from 'react';
import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  TouchableOpacity,
  View,
  useWindowDimensions,
} from 'react-native';

import {
  CloseButton,
  FeedbackToast,
  SecondaryButton,
  CustomScroll,
  CustomStatus,
  Icon,
  StateAvatar,
  ReadOnlyField,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import {useBlocks} from '../../../shared/blocks/BlocksProvider';
import {usePresenceStatuses} from '../../../shared/realtime/RealtimeProvider';
import {useCachedOwnProfile} from '../../../shared/profile/ProfileProvider';

import type {ServerMember} from '../../server/model/ServerModel';
import {
  getMemberStateColor,
  getMemberStateLabel,
} from '../../../shared/utils/memberState';
import {DmAvatarPreview} from '../../../shared/components/DmAvatarPreview';
import {formatMemberSince} from '../../../shared/format/memberSince';
import {FadeModal} from '../../../shared/components/FadeModal';
import {usePublicProfile} from '../viewmodel/usePublicProfile';

type PublicProfileModalProps = Parameters<typeof PublicProfileModalContent>[0];

export function PublicProfileModal(props: PublicProfileModalProps) {
  if (!props.visible || !props.member) return null;
  return (
    <PublicProfileModalContent
      key={props.member.username ?? props.member.id}
      {...props}
    />
  );
}

type ProfileMember = ServerMember & {
  joinedAt?: string;
  createdAt?: string;
};

function PublicProfileModalContent({
  member: selectedMember,
  visible,
  onClose,
  onAvatarPress,
  onCallPress,
  onVideoCallPress,
  onMessagePress,
  onReportPress,
  avatarPreviewVisible = false,
  onAvatarPreviewClose,
  blurred = true,
  joinedAt,
  createdAt,
}: {
  member: ProfileMember | null;
  visible: boolean;
  onClose: () => void;
  onAvatarPress: () => void;
  /** Llamar al miembro; sin handler no se muestra el botón. */
  onCallPress?: () => void;
  /** Videollamar al miembro; sin handler no se muestra el botón. */
  onVideoCallPress?: () => void;
  onMessagePress?: () => void;
  /** Reportar al miembro a los moderadores; ausente en el propio perfil. */
  onReportPress?: () => void;
  avatarPreviewVisible?: boolean;
  onAvatarPreviewClose?: () => void;
  blurred?: boolean;
  joinedAt?: string;
  createdAt?: string;
}) {
  const {width: viewportWidth, height: viewportHeight} = useWindowDimensions();
  const isMobile = viewportWidth < 520;
  // En native `flex: 1` sobre un padre con alto automático colapsa la tarjeta
  // (flexBasis 0 gana sobre height): quedaba solo con el padding, sin
  // contenido. Se dimensiona por contenido y se limita al viewport.
  const cardMaxHeight = isMobile
    ? Math.min(viewportHeight * 0.85, 600)
    : viewportHeight * 0.9;

  const {member, loading, error, retry} = usePublicProfile(selectedMember);
  const presence = usePresenceStatuses([member?.username]).get(
    member?.username?.toLowerCase() ?? '',
  );
  const ownProfile = useCachedOwnProfile();
  const {isBlocked, unblock, requestBlock} = useBlocks();
  const [blocking, setBlocking] = useState(false);
  const [blockError, setBlockError] = useState<string | null>(null);
  if (!member) return null;

  const memberSince =
    joinedAt ?? createdAt ?? member.joinedAt ?? member.createdAt;
  const username = member.username ?? null;
  const ownUsername = ownProfile?.username?.trim().toLowerCase() ?? null;
  const isOwnProfile =
    Boolean(username) &&
    Boolean(ownUsername) &&
    username?.trim().toLowerCase() === ownUsername;
  const blocked = isBlocked(username);

  const handleBlockPress = async () => {
    if (!username) return;
    if (!blocked) {
      requestBlock(username, member.name);
      return;
    }
    setBlocking(true);
    setBlockError(null);
    try {
      await unblock(username);
    } catch {
      setBlockError('No se pudo desbloquear. Intentá de nuevo.');
    } finally {
      setBlocking(false);
    }
  };

  return (
    <>
      <FadeModal
        visible={visible}
        onClose={onClose}
        testID="member-profile"
        backdropTestID="member-profile-backdrop"
        blurred={blurred}>
        <View
          testID="member-profile-card"
          style={[
            styles.modal,
            isMobile && {width: Math.min(viewportWidth * 0.92, 480)},
            {maxHeight: cardMaxHeight},
          ]}>
          <CloseButton onClose={onClose} testID="member-profile-close" />

          <CustomScroll
            testID="member-profile-scroll"
            contentSized
            style={styles.scroll}
            contentContainerStyle={styles.content}>
            <View style={styles.header} testID="member-profile-identity">
              <View style={styles.avatarStatusRow}>
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel={`Ampliar foto del perfil de ${member.name}`}
                  testID="member-profile-avatar"
                  style={styles.avatarContainer}
                  onPress={onAvatarPress}>
                  <StateAvatar
                    label={member.initials}
                    color={member.color}
                    uri={member.photo}
                    crop={member.avatarCrop}
                    size={96}
                    testID="member-profile-avatar-image"
                    stateColor={getMemberStateColor(member, presence)}
                    indicatorTestID="member-profile-state"
                  />
                </Pressable>
                {member.statusText?.trim() ? (
                  <View style={styles.identityStatus}>
                    <CustomStatus
                      value={member.statusText}
                      bubble
                      testID="member-profile-custom-status"
                    />
                  </View>
                ) : null}
              </View>
              <View style={styles.identity}>
                <Text
                  variant="title"
                  style={styles.identityText}
                  numberOfLines={2}>
                  {member.name}
                </Text>
                <Text
                  variant="muted"
                  style={styles.identityText}
                  numberOfLines={2}>
                  @{member.username ?? member.name}
                </Text>
              </View>
            </View>

            {loading ? (
              <View
                style={styles.syncRow}
                accessibilityRole="progressbar"
                accessibilityLabel="Cargando perfil público">
                <ActivityIndicator size="small" color={colors.textMuted} />
                <Text variant="muted">Actualizando perfil…</Text>
              </View>
            ) : error ? (
              <View style={styles.syncRow}>
                <Text variant="error">{error}</Text>
                <SecondaryButton
                  title="Reintentar"
                  accessibilityLabel="Reintentar carga del perfil público"
                  onPress={retry}
                />
              </View>
            ) : null}

            <ReadOnlyField label="Descripción">
              <Text variant="body">
                {member.description?.trim() || 'Sin descripción.'}
              </Text>
            </ReadOnlyField>

            <ReadOnlyField label="Disponibilidad">
              <View style={styles.statusRow}>
                <View
                  style={[
                    styles.statusDot,
                    {
                      backgroundColor: getMemberStateColor(member, presence),
                    },
                  ]}
                />
                <Text variant="body">
                  {getMemberStateLabel(member, presence)}
                </Text>
              </View>
            </ReadOnlyField>

            <View style={styles.actionsColumn}>
              {onCallPress ? (
                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel={`Llamar a ${member.name}`}
                  style={styles.actionIconButton}
                  onPress={onCallPress}>
                  <Icon
                    name="call"
                    color={colors.textMuted}
                    width={20}
                    height={20}
                  />
                </TouchableOpacity>
              ) : null}
              {onVideoCallPress ? (
                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel={`Videollamar a ${member.name}`}
                  style={styles.actionIconButton}
                  onPress={onVideoCallPress}>
                  <Icon
                    name="camera"
                    color={colors.textMuted}
                    width={20}
                    height={20}
                  />
                </TouchableOpacity>
              ) : null}
              {onMessagePress ? (
                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel={`Enviar mensaje a ${member.name}`}
                  style={styles.actionIconButton}
                  onPress={onMessagePress}>
                  <Icon
                    name="message"
                    color={colors.textMuted}
                    width={20}
                    height={20}
                  />
                </TouchableOpacity>
              ) : null}
              {onReportPress ? (
                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel={`Reportar a ${member.name}`}
                  testID="member-profile-report"
                  style={styles.actionIconButton}
                  onPress={onReportPress}>
                  <Icon
                    name="errorOutline"
                    color={colors.textMuted}
                    width={20}
                    height={20}
                  />
                </TouchableOpacity>
              ) : null}
            </View>

            {memberSince ? (
              <ReadOnlyField label="Miembro desde">
                <Text variant="body">
                  {formatMemberSince(memberSince) ?? memberSince}
                </Text>
              </ReadOnlyField>
            ) : null}

            {/* Acción destructiva: al final, después de los datos del perfil. */}
            {username && !isOwnProfile ? (
              <TouchableOpacity
                accessibilityRole="button"
                accessibilityLabel={
                  blocked
                    ? `Desbloquear a ${member.name}`
                    : `Bloquear a ${member.name}`
                }
                accessibilityState={{disabled: blocking}}
                testID="member-profile-block"
                accessibilityHint={
                  blocked
                    ? 'Van a poder volver a iniciar mensajes directos y llamadas privadas.'
                    : 'Ninguno de los dos podrá iniciar mensajes directos ni llamadas privadas.'
                }
                style={styles.blockAction}
                activeOpacity={0.75}
                disabled={blocking}
                onPress={() => void handleBlockPress()}>
                <Icon
                  name={blocked ? 'undo' : 'block'}
                  color={blocked ? colors.textMuted : colors.danger}
                  width={18}
                  height={18}
                />
                <Text
                  variant="body"
                  style={
                    blocked
                      ? styles.unblockActionTitle
                      : styles.blockActionTitle
                  }>
                  {blocked ? 'Desbloquear usuario' : 'Bloquear usuario'}
                </Text>
                {blocking ? (
                  <ActivityIndicator
                    size="small"
                    color={colors.textMuted}
                    accessibilityLabel="Actualizando bloqueo"
                  />
                ) : null}
              </TouchableOpacity>
            ) : null}
          </CustomScroll>
        </View>
        {avatarPreviewVisible ? (
          <DmAvatarPreview
            user={member}
            visible={avatarPreviewVisible}
            onClose={onAvatarPreviewClose ?? onClose}
          />
        ) : null}
      </FadeModal>
      <FeedbackToast
        visible={Boolean(blockError)}
        message={blockError ?? ''}
        onDismiss={() => setBlockError(null)}
        testID="member-profile-block-error"
      />
    </>
  );
}

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.md,
  },
  modal: {
    width: 480,
    maxWidth: '92%',
    backgroundColor: colors.card,
    borderRadius: radii.md,
    overflow: 'hidden',
    padding: spacing.xl,
    paddingTop: spacing.xl + spacing.md,
    zIndex: 1,
  },

  content: {
    gap: spacing.lg,
  },
  scroll: {
    // RN no encoge por defecto (flexShrink 0): sin esto el contenido largo
    // desbordaría la tarjeta en vez de hacer scroll dentro de ella.
    flexShrink: 1,
  },
  header: {
    flexDirection: 'column',
    alignItems: 'flex-start',
    gap: spacing.md,
    paddingBottom: spacing.md,
  },
  avatarStatusRow: {
    width: '100%',
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
  },
  avatarContainer: {
    width: 96,
    height: 96,
    position: 'relative',
    flexShrink: 0,
  },
  identityStatus: {
    flex: 1,
    minWidth: 0,
    alignItems: 'flex-start',
  },
  identity: {
    width: '100%',
    alignItems: 'flex-start',
    gap: spacing.xs,
    minWidth: 0,
  },
  identityText: {
    maxWidth: '100%',
    textAlign: 'left',
  },
  statusSection: {
    width: '100%',
    alignItems: 'center',
  },
  actionsColumn: {
    position: 'absolute',
    right: spacing.sm,
    top: spacing.sm + 36 + spacing.sm,
    gap: spacing.md,
  },
  actionIconButton: {
    width: 36,
    height: 36,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  // Mismo peso que los botones de acción del perfil: una línea, ancho al contenido.
  blockAction: {
    alignSelf: 'flex-start',
    minHeight: 36,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.input,
  },
  blockActionTitle: {
    color: colors.danger,
  },
  unblockActionTitle: {
    color: colors.textPrimary,
  },
  statusRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  syncRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'center',
    gap: spacing.sm,
  },
  statusDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
  },
});
