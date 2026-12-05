import {ActivityIndicator, View} from 'react-native';

import type {CompactProfile} from '@discordia/contracts';
import {
  SecondaryButton,
  StateAvatar,
  Text,
  colors,
} from '@discordia/design-system';
import {statusOptionForState} from '../../model/profileStatus';
import {styles} from '../UserProfileModal.styles';

type CompactProfileContentProps = {
  profile: CompactProfile | null;
  loading: boolean;
  onRetry: () => void;
};

/** Contenido transitorio del mismo card que luego muestra el perfil editable. */
export function CompactProfileContent({
  profile,
  loading,
  onRetry,
}: CompactProfileContentProps) {
  return (
    <View style={styles.compactContent}>
      {profile ? (
        <View
          accessible
          accessibilityLabel={`Estado: ${statusOptionForState(profile.state).label}`}>
          <StateAvatar
            label={
              profile.alias.trim().slice(0, 1).toUpperCase() ||
              profile.username.slice(0, 1).toUpperCase()
            }
            color={profile.fallbackColor}
            uri={profile.photo}
            crop={profile.avatarCrop}
            size={96}
            stateColor={statusOptionForState(profile.state).color}
            testID="cached-profile-avatar"
            indicatorTestID="cached-profile-state-indicator"
          />
        </View>
      ) : null}
      {profile ? (
        <Text variant="title" style={styles.cachedName}>
          {profile.alias || profile.username}
        </Text>
      ) : null}
      {profile?.description ? (
        <Text variant="body" style={styles.cachedDescription}>
          {profile.description}
        </Text>
      ) : null}
      {loading ? (
        <View style={styles.loadingRow} testID="profile-loading-message">
          <ActivityIndicator
            accessibilityLabel="Cargando perfil"
            color={colors.textMuted}
          />
          <Text variant="muted">Cargando información del perfil...</Text>
        </View>
      ) : (
        <Text variant="body" style={styles.cachedMessage}>
          {profile
            ? 'No pudimos actualizar la información. Se muestra tu perfil guardado.'
            : 'No se pudo cargar el perfil.'}
        </Text>
      )}
      {!loading ? (
        <SecondaryButton
          title="Reintentar"
          accessibilityLabel="Reintentar carga de perfil"
          textColor={colors.textPrimary}
          onPress={onRetry}
        />
      ) : null}
    </View>
  );
}
