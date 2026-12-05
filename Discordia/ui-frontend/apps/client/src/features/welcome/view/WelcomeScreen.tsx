import {useState} from 'react';
import {
  Pressable,
  StyleSheet,
  View,
  useWindowDimensions,
  type ImageSourcePropType,
} from 'react-native';

import {
  Avatar,
  Brand,
  CustomScroll,
  DiscordiaMascot,
  Icon,
  Screen,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import {useIsCompactLayout} from '../../../shared/layout/useIsCompactLayout';
import {GithubLogo} from './components/GithubLogo';

type Person = {
  id: string;
  name: string;
  email?: string;
  github?: string;
  photo: ImageSourcePropType | null;
};

const TEAM: Person[] = [
  {
    id: 'mateo',
    email: 'mvserrano@fi.uba.ar',
    github: 'https://github.com/Mateo-Serrano-2004',
    name: 'Mateo Serrano',
    photo: require('../../../../assets/images/team/mateo.jpg'),
  },
  {
    id: 'jonathan',
    email: 'jgdominguez@fi.uba.ar',
    github: 'https://github.com/dominguez-j',
    name: 'Jonathan Dominguez',
    photo: require('../../../../assets/images/team/jonathan.jpg'),
  },
  {
    id: 'federico',
    email: 'fzanor@fi.uba.ar',
    github: 'https://github.com/fedeza01',
    name: 'Federico Zanor',
    photo: require('../../../../assets/images/team/federico.jpg'),
  },
  {
    id: 'joaquin',
    email: 'jschapira@fi.uba.ar',
    github: 'https://github.com/joaquinschapira',
    name: 'Joaquín Schapira',
    photo: require('../../../../assets/images/team/joaquin.jpg'),
  },
  {
    id: 'victor',
    email: 'voliva@fi.uba.ar',
    github: 'https://github.com/VictorAOM',
    name: 'Victor Oliva',
    photo: require('../../../../assets/images/team/victor.jpg'),
  },
  {
    id: 'santiago',
    email: 'srocco@fi.uba.ar',
    github: 'https://github.com/SantiagoRocco',
    name: 'Santiago Rocco',
    photo: require('../../../../assets/images/team/santiago.jpg'),
  },
];

const CORRECTOR: Person = {
  id: 'jose',
  name: 'Jose Slavkis',
  photo: require('../../../../assets/images/team/jose.jpg'),
};

function initials(name: string) {
  return name
    .split(' ')
    .map(part => part.charAt(0))
    .join('')
    .slice(0, 2);
}

const MEMBER_CARD_WIDTH = 232;
const TEAM_COLUMNS = 3;
const GITHUB_LOGO_SIZE = 18;
const GITHUB_BUTTON_SIZE = 32;
const GITHUB_HIT_SLOP = (minTouchTarget - GITHUB_BUTTON_SIZE) / 2;
const MEMBER_AVATAR_SIZE = 72;
const MEMBER_AVATAR_SIZE_COMPACT = 56;
const CORRECTOR_AVATAR_SIZE = 64;

// Ilustración decorativa: se reutiliza el PNG original, sin imágenes nuevas.
function WelcomeIllustration({size}: {size: number}) {
  const orbSize = size * 0.78;
  const tile = Math.max(36, Math.min(62, size * 0.18));
  return (
    <View style={[styles.illustration, {width: size, height: size}]}>
      <View
        pointerEvents="none"
        style={[
          styles.orbit,
          {width: size * 0.92, height: size * 0.92, borderRadius: size / 2},
        ]}
      />
      <View
        pointerEvents="none"
        style={[
          styles.orb,
          {width: orbSize, height: orbSize, borderRadius: orbSize / 2},
        ]}
      />
      <DiscordiaMascot
        size={size * 0.68}
        accessibilityLabel="Capibara de Discordia con un globo de chat"
      />
      <View
        pointerEvents="none"
        accessible={false}
        style={[
          styles.artTile,
          styles.chatTile,
          {width: tile, height: tile * 0.83},
        ]}>
        <Icon
          name="message"
          color={colors.accent}
          width={tile * 0.49}
          height={tile * 0.49}
        />
      </View>
      <View
        pointerEvents="none"
        accessible={false}
        style={[
          styles.artTile,
          styles.videoTile,
          {width: tile, height: tile * 0.83},
        ]}>
        <Icon
          name="camera"
          color={colors.accent}
          width={tile * 0.51}
          height={tile * 0.51}
        />
      </View>
    </View>
  );
}

function WelcomeAction({
  title,
  onPress,
  testID,
  primary = false,
  compact = false,
}: {
  title: string;
  onPress: () => void;
  testID?: string;
  primary?: boolean;
  compact?: boolean;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={title}
      testID={testID}
      onPress={onPress}
      style={({pressed}) => [
        styles.cta,
        primary ? styles.ctaPrimary : styles.ctaSecondary,
        compact && styles.ctaRound,
        compact && !primary && styles.ctaSecondaryCompact,
        pressed && styles.pressed,
      ]}>
      <Text style={[styles.ctaText, primary && styles.ctaPrimaryText]}>
        {title}
      </Text>
    </Pressable>
  );
}

export function WelcomeScreen({
  onLoginPress,
  onRegisterPress,
  onOpenLink,
}: {
  onLoginPress: () => void;
  onRegisterPress: () => void;
  onOpenLink: (url: string) => void;
}) {
  const compact = useIsCompactLayout();
  const {width, height} = useWindowDimensions();
  const [showTeam, setShowTeam] = useState(false);
  const [viewportHeight, setViewportHeight] = useState(0);
  const teamOnly = showTeam;
  // El ScrollView mide el espacio real (descontando safe areas y header).
  // minHeight, nunca height: las pantallas bajas pueden crecer y scrollear.
  const availableHeight = Math.max(0, viewportHeight || height);
  const short = availableHeight < 620;
  const artSize = compact
    ? Math.max(
        144,
        Math.min(
          short ? 206 : 290,
          width - 56,
          availableHeight * (short ? 0.33 : 0.4),
        ),
      )
    : Math.max(260, Math.min(460, (width - 120) * 0.42, availableHeight * 0.7));
  const desktopTitleSize = Math.max(
    40,
    Math.min(64, Math.round(width * 0.044)),
  );
  const openTeam = () => setShowTeam(true);
  const goHome = () => setShowTeam(false);

  const actions = (
    <View
      testID="welcome-actions"
      style={[styles.actions, compact && styles.actionsCompact]}>
      <WelcomeAction
        title="Iniciar sesión"
        onPress={onLoginPress}
        testID="welcome-login"
        primary
        compact={compact}
      />
      <WelcomeAction
        title="Crear una cuenta"
        onPress={onRegisterPress}
        testID="welcome-register"
        compact={compact}
      />
    </View>
  );
  const footer = (
    <View style={[styles.footer, compact && styles.footerCompact]}>
      {!compact && <Text variant="hint">Discordia · FIUBA</Text>}
      <Pressable
        accessibilityRole="button"
        onPress={openTeam}
        testID="welcome-team-footer"
        style={styles.footerLink}>
        <Text variant="muted" style={styles.footerText}>
          Diseñado por Discord Orbs
        </Text>
        <Icon
          name="chevronRight"
          color={colors.accent}
          width={18}
          height={18}
        />
      </Pressable>
    </View>
  );

  return (
    <Screen>
      {!compact && (
        <View style={styles.headerShell}>
          <View style={styles.header}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Ir al inicio"
              onPress={goHome}>
              <Brand />
            </Pressable>
            <View style={styles.headerNav}>
              {teamOnly && (
                <Pressable
                  accessibilityRole="button"
                  onPress={goHome}
                  testID="welcome-desktop-home"
                  style={styles.headerAction}>
                  <Text style={styles.navText}>Inicio</Text>
                </Pressable>
              )}
              <Pressable
                accessibilityRole="button"
                accessibilityState={{selected: teamOnly}}
                onPress={openTeam}
                testID="welcome-team-toggle"
                style={styles.headerAction}>
                <Text style={[styles.navText, teamOnly && styles.navActive]}>
                  El equipo
                </Text>
              </Pressable>
              <Pressable
                accessibilityRole="button"
                onPress={onLoginPress}
                testID="welcome-header-login"
                style={[styles.headerAction, styles.headerLogin]}>
                <Text style={styles.navText}>Iniciar sesión</Text>
              </Pressable>
            </View>
          </View>
        </View>
      )}
      {compact && teamOnly && (
        <View style={styles.mobileTeamHeader}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Volver al inicio"
            onPress={goHome}
            testID="welcome-team-back"
            style={styles.headerAction}>
            <Icon
              name="arrowBack"
              width={24}
              height={24}
              color={colors.textPrimary}
            />
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Ir al inicio"
            onPress={goHome}
            testID="welcome-team-brand">
            <Brand />
          </Pressable>
          <View style={{width: minTouchTarget}} />
        </View>
      )}
      <CustomScroll
        key={teamOnly ? 'team' : 'welcome'}
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        onLayout={event => setViewportHeight(event.nativeEvent.layout.height)}
        testID="welcome-scroll">
        {!teamOnly &&
          (compact ? (
            <View
              testID="welcome-mobile-page"
              style={[
                styles.mobilePage,
                {minHeight: availableHeight},
                short && styles.mobilePageShort,
              ]}>
              <View style={styles.mobileBrand}>
                <Brand />
              </View>
              <View
                style={[styles.mobileHero, short && styles.mobileHeroShort]}>
                <WelcomeIllustration size={artSize} />
                <Text
                  variant="title"
                  style={[
                    styles.mobileTitle,
                    short && styles.mobileTitleShort,
                  ]}>
                  ¡Bienvenido a Discordia!
                </Text>
                <Text variant="subtitle" style={styles.mobileSubtitle}>
                  Tu comunidad, tus amigos, un solo lugar.
                </Text>
              </View>
              <View style={styles.mobileBottom}>
                {actions}
                {footer}
              </View>
            </View>
          ) : (
            <View
              testID="welcome-desktop-page"
              style={[
                styles.desktopPage,
                {minHeight: availableHeight},
                short && styles.desktopPageShort,
              ]}>
              <View style={styles.hero}>
                <View style={styles.heroCopy}>
                  <Text variant="label" style={styles.eyebrow}>
                    TU ESPACIO PARA CONECTAR
                  </Text>
                  <Text
                    variant="title"
                    style={[
                      styles.desktopTitle,
                      {
                        fontSize: desktopTitleSize,
                        lineHeight: Math.round(desktopTitleSize * 1.12),
                      },
                    ]}>
                    Tu comunidad, tus amigos,{' '}
                    <Text
                      style={[
                        styles.accentTitle,
                        {
                          fontSize: desktopTitleSize,
                          lineHeight: Math.round(desktopTitleSize * 1.12),
                        },
                      ]}>
                      un solo lugar.
                    </Text>
                  </Text>
                  <Text variant="subtitle" style={styles.desktopSubtitle}>
                    Conversá, compartí y armá espacios que se sientan propios.
                    Desde cualquier dispositivo.
                  </Text>
                  {actions}
                </View>
                <View style={styles.desktopVisual}>
                  <WelcomeIllustration size={artSize} />
                </View>
              </View>
              {footer}
            </View>
          ))}
        {teamOnly && !compact && (
          <View
            style={[styles.desktopTeamPage, {minHeight: availableHeight}]}
            testID="welcome-team-section">
            <View style={styles.desktopTeamContent}>
              <View style={styles.desktopTeamIntro}>
                <Text variant="label" style={styles.eyebrow}>
                  DETRÁS DE DISCORDIA
                </Text>
                <Text variant="title" style={styles.desktopTeamTitle}>
                  Somos Discord Orbs.
                </Text>
                <Text variant="muted" style={styles.desktopTeamSubtitle}>
                  Seis personas, una experiencia pensada de punta a punta.
                </Text>
              </View>
              <View
                style={styles.desktopTeamGrid}
                testID="welcome-desktop-team-grid">
                {TEAM.map(member => (
                  <View
                    key={member.id}
                    style={styles.desktopMember}
                    testID={`welcome-member-${member.id}`}>
                    <Avatar
                      label={initials(member.name)}
                      color={colors.pending}
                      source={member.photo}
                      size={92}
                      testID={`welcome-avatar-${member.id}`}
                    />
                    <Text variant="body" style={styles.desktopMemberName}>
                      {member.name}
                    </Text>
                    {member.email && (
                      <Text
                        variant="hint"
                        selectable
                        style={styles.memberEmail}>
                        {member.email}
                      </Text>
                    )}
                    {member.github && (
                      <Pressable
                        accessibilityRole="link"
                        accessibilityLabel={`GitHub de ${member.name}`}
                        testID={`welcome-github-${member.id}`}
                        onPress={() =>
                          member.github && onOpenLink(member.github)
                        }
                        style={({pressed}) => [
                          styles.desktopGithub,
                          pressed && styles.githubPressed,
                        ]}>
                        <GithubLogo
                          size={GITHUB_LOGO_SIZE}
                          color={colors.textMuted}
                        />
                        <Text variant="hint">GitHub</Text>
                      </Pressable>
                    )}
                  </View>
                ))}
              </View>
              <View style={styles.desktopCorrectorSection}>
                <Text variant="label" style={styles.correctorLabel}>
                  ACOMPAÑAMIENTO ACADÉMICO
                </Text>
                <View
                  style={styles.desktopCorrector}
                  testID="welcome-corrector">
                  <Avatar
                    label={initials(CORRECTOR.name)}
                    color={colors.pending}
                    source={CORRECTOR.photo}
                    size={64}
                    ringColor={colors.accent}
                    testID={`welcome-avatar-${CORRECTOR.id}`}
                  />
                  <View style={styles.correctorText}>
                    <Text variant="body" style={styles.memberName}>
                      {CORRECTOR.name}
                    </Text>
                    <Text variant="muted">Nuestro corrector</Text>
                  </View>
                </View>
                <Text variant="hint" style={styles.teamCredit}>
                  Facultad de Ingeniería · Universidad de Buenos Aires
                </Text>
              </View>
            </View>
            <View style={styles.footer}>
              <Text variant="hint">Discordia · FIUBA</Text>
              <Pressable
                accessibilityRole="button"
                onPress={goHome}
                style={styles.footerLink}
                testID="welcome-desktop-team-back">
                <Text variant="muted" style={styles.footerText}>
                  Volver al inicio
                </Text>
                <Icon
                  name="chevronRight"
                  color={colors.accent}
                  width={18}
                  height={18}
                />
              </Pressable>
            </View>
          </View>
        )}
        {compact && teamOnly && (
          <View
            style={[styles.teamPage, styles.teamPageCompact]}
            testID="welcome-team-section">
            <View style={styles.teamSection}>
              <Text variant="title" style={styles.centered}>
                Discord Orbs
              </Text>
              <Text
                variant="muted"
                style={[styles.centered, styles.teamSubtitle]}>
                Seis personas, una experiencia pensada de punta a punta.
              </Text>
              <View
                style={[styles.teamGrid, compact && styles.teamGridCompact]}>
                {TEAM.map(member => (
                  <View
                    key={member.id}
                    style={[
                      styles.memberCard,
                      compact && styles.memberCardCompact,
                    ]}
                    testID={`welcome-member-${member.id}`}>
                    {member.github ? (
                      <Pressable
                        accessibilityRole="link"
                        accessibilityLabel={`GitHub de ${member.name}`}
                        onPress={() =>
                          member.github && onOpenLink(member.github)
                        }
                        hitSlop={GITHUB_HIT_SLOP}
                        testID={`welcome-github-${member.id}`}
                        style={({pressed}) => [
                          styles.github,
                          pressed && styles.githubPressed,
                        ]}>
                        <GithubLogo
                          size={GITHUB_LOGO_SIZE}
                          color={colors.textMuted}
                        />
                      </Pressable>
                    ) : null}
                    <Avatar
                      label={initials(member.name)}
                      color={colors.pending}
                      source={member.photo}
                      size={
                        compact
                          ? MEMBER_AVATAR_SIZE_COMPACT
                          : MEMBER_AVATAR_SIZE
                      }
                      testID={`welcome-avatar-${member.id}`}
                    />
                    <View
                      style={[
                        styles.memberText,
                        compact && styles.memberTextCompact,
                      ]}>
                      <Text
                        variant="body"
                        style={[styles.memberName, compact && styles.centered]}>
                        {member.name}
                      </Text>
                      {member.email ? (
                        <Text
                          variant="hint"
                          selectable
                          style={[
                            styles.memberEmail,
                            compact && styles.memberEmailCompact,
                          ]}>
                          {member.email}
                        </Text>
                      ) : null}
                    </View>
                  </View>
                ))}
              </View>
            </View>
            <View style={styles.correctorSection}>
              <Text variant="label" style={styles.correctorLabel}>
                CORRECCIÓN
              </Text>
              <View style={styles.correctorCard} testID="welcome-corrector">
                <Avatar
                  label={initials(CORRECTOR.name)}
                  color={colors.pending}
                  source={CORRECTOR.photo}
                  size={CORRECTOR_AVATAR_SIZE}
                  ringColor={colors.accent}
                  testID={`welcome-avatar-${CORRECTOR.id}`}
                />
                <View style={styles.correctorText}>
                  <Text variant="body" style={styles.memberName}>
                    {CORRECTOR.name}
                  </Text>
                  <Text variant="muted">Nuestro corrector</Text>
                </View>
              </View>
            </View>
            {compact && (
              <WelcomeAction
                title="Volver al inicio"
                onPress={goHome}
                compact
              />
            )}
            <Text variant="hint" style={styles.teamCredit}>
              Facultad de Ingeniería · Universidad de Buenos Aires
            </Text>
          </View>
        )}
      </CustomScroll>
    </Screen>
  );
}

const styles = StyleSheet.create({
  scroll: {flex: 1, minHeight: 0},
  scrollContent: {flexGrow: 1, alignItems: 'stretch'},
  headerShell: {borderBottomWidth: 1, borderBottomColor: colors.divider},
  header: {
    width: '100%',
    maxWidth: 1280,
    alignSelf: 'center',
    paddingHorizontal: 40,
    minHeight: 76,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  headerNav: {flexDirection: 'row', alignItems: 'center', gap: spacing.md},
  headerAction: {
    minHeight: minTouchTarget,
    minWidth: minTouchTarget,
    paddingHorizontal: spacing.sm,
    justifyContent: 'center',
    alignItems: 'center',
  },
  headerLogin: {
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: 10,
    paddingHorizontal: spacing.md,
  },
  navText: {fontWeight: '600', color: '#C0C6D1'},
  navActive: {color: colors.accent},
  desktopTeamPage: {
    width: '100%',
    maxWidth: 1280,
    alignSelf: 'center',
    flexShrink: 0,
    paddingHorizontal: 40,
    justifyContent: 'space-between',
  },
  desktopTeamContent: {
    width: '100%',
    maxWidth: 880,
    alignSelf: 'center',
    paddingTop: 44,
    paddingBottom: 36,
    gap: 32,
  },
  desktopTeamIntro: {alignItems: 'center', gap: 12},
  desktopTeamTitle: {
    fontSize: 44,
    lineHeight: 52,
    textAlign: 'center',
    letterSpacing: -1.2,
    fontWeight: '700',
  },
  desktopTeamSubtitle: {fontSize: 16, lineHeight: 24, textAlign: 'center'},
  desktopTeamGrid: {
    width: '100%',
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'space-between',
    rowGap: 26,
  },
  desktopMember: {
    width: '31%',
    minWidth: 0,
    alignItems: 'center',
    paddingVertical: 8,
    gap: 7,
  },
  desktopMemberName: {fontWeight: '600', fontSize: 17, textAlign: 'center'},
  desktopGithub: {
    minHeight: minTouchTarget,
    paddingHorizontal: 12,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.xs,
    borderRadius: radii.md,
  },
  desktopCorrectorSection: {
    width: '100%',
    borderTopWidth: 1,
    borderTopColor: colors.divider,
    paddingTop: 24,
    alignItems: 'center',
    gap: 16,
  },
  desktopCorrector: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    paddingVertical: spacing.xs,
  },
  desktopPage: {
    width: '100%',
    maxWidth: 1280,
    alignSelf: 'center',
    paddingHorizontal: 40,
    paddingTop: 32,
    flexShrink: 0,
    justifyContent: 'space-between',
  },
  desktopPageShort: {paddingTop: spacing.lg},
  hero: {
    width: '100%',
    flexGrow: 1,
    flexShrink: 0,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xl,
  },
  heroCopy: {
    flexBasis: 0,
    flexGrow: 1,
    flexShrink: 1,
    minWidth: 0,
    gap: spacing.lg,
    paddingVertical: spacing.lg,
  },
  eyebrow: {
    color: colors.accent,
    fontSize: 12,
    letterSpacing: 2,
    fontWeight: '700',
  },
  desktopTitle: {fontWeight: '700', letterSpacing: -1.5},
  accentTitle: {color: colors.accent, fontWeight: '700', letterSpacing: -1.5},
  desktopSubtitle: {fontSize: 17, lineHeight: 26, maxWidth: 490, marginTop: 0},
  desktopVisual: {
    flexBasis: 0,
    flexGrow: 1,
    flexShrink: 1,
    minWidth: 0,
    alignItems: 'center',
    justifyContent: 'center',
  },
  illustration: {
    position: 'relative',
    alignItems: 'center',
    justifyContent: 'center',
    flexShrink: 0,
  },
  orbit: {
    position: 'absolute',
    borderWidth: 1,
    borderColor: '#264138',
    borderStyle: 'dashed',
  },
  orb: {position: 'absolute', backgroundColor: colors.successSurface},
  artTile: {
    position: 'absolute',
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: '#1A2A25',
    borderWidth: 1,
    borderColor: '#305247',
    borderRadius: 12,
  },
  chatTile: {left: '5%', top: '20%', transform: [{rotate: '-9deg'}]},
  videoTile: {right: '4%', bottom: '15%', transform: [{rotate: '8deg'}]},
  actions: {
    flexDirection: 'column',
    alignItems: 'stretch',
    gap: 10,
    width: '100%',
    maxWidth: 365,
    marginTop: spacing.xs,
  },
  actionsCompact: {maxWidth: '100%', marginTop: 0},
  cta: {
    minHeight: 52,
    paddingVertical: 14,
    paddingHorizontal: 16,
    borderRadius: 10,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
  },
  ctaPrimary: {backgroundColor: colors.accent, borderColor: colors.accent},
  ctaSecondary: {backgroundColor: colors.background, borderColor: '#363C48'},
  ctaRound: {borderRadius: 30},
  ctaSecondaryCompact: {backgroundColor: '#292D38', borderColor: '#292D38'},
  ctaText: {fontSize: 16, fontWeight: '700', textAlign: 'center'},
  ctaPrimaryText: {color: colors.accentText},
  pressed: {opacity: 0.78},
  footer: {
    flexShrink: 0,
    width: '100%',
    borderTopWidth: 1,
    borderTopColor: colors.divider,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingVertical: spacing.sm,
  },
  footerCompact: {
    borderTopWidth: 0,
    justifyContent: 'center',
    paddingVertical: 0,
  },
  footerLink: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.xs,
    minHeight: minTouchTarget,
  },
  footerText: {fontSize: 12, textAlign: 'center'},
  mobilePage: {
    width: '100%',
    maxWidth: 480,
    alignSelf: 'center',
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.lg,
    paddingBottom: spacing.sm,
    flexShrink: 0,
    justifyContent: 'space-between',
  },
  mobilePageShort: {paddingTop: spacing.sm, paddingHorizontal: spacing.md},
  mobileBrand: {alignItems: 'center', justifyContent: 'center', flexShrink: 0},
  mobileHero: {
    flexGrow: 1,
    flexShrink: 0,
    alignItems: 'center',
    justifyContent: 'center',
    gap: 12,
    paddingVertical: spacing.md,
  },
  mobileHeroShort: {gap: spacing.sm, paddingVertical: spacing.sm},
  mobileTitle: {
    fontSize: 30,
    lineHeight: 36,
    textAlign: 'center',
    letterSpacing: -0.5,
  },
  mobileTitleShort: {fontSize: 25, lineHeight: 30},
  mobileSubtitle: {
    fontSize: 15,
    lineHeight: 22,
    textAlign: 'center',
    maxWidth: 320,
    marginTop: 0,
  },
  mobileBottom: {flexShrink: 0, gap: spacing.sm},
  mobileTeamHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.md,
    minHeight: 56,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
  },
  teamPage: {
    width: '100%',
    maxWidth: 1280,
    alignSelf: 'center',
    flexShrink: 0,
    paddingHorizontal: spacing.lg,
    paddingTop: 52,
    paddingBottom: spacing.xl,
    gap: spacing.xl,
  },
  teamPageCompact: {
    maxWidth: 480,
    paddingHorizontal: spacing.md,
    paddingTop: spacing.lg,
    gap: spacing.lg,
  },
  teamSection: {width: '100%', alignItems: 'center', gap: spacing.sm},
  centered: {textAlign: 'center'},
  teamSubtitle: {marginBottom: spacing.md},
  teamGrid: {
    width: '100%',
    maxWidth:
      MEMBER_CARD_WIDTH * TEAM_COLUMNS + spacing.md * (TEAM_COLUMNS - 1),
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    gap: spacing.md,
  },
  memberCard: {
    position: 'relative',
    width: MEMBER_CARD_WIDTH,
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: 12,
    padding: spacing.md,
  },
  teamGridCompact: {maxWidth: 460, gap: spacing.sm},
  memberCardCompact: {
    width: '48%',
    minWidth: 0,
    flexDirection: 'column',
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.md,
    gap: spacing.sm,
  },
  github: {
    position: 'absolute',
    top: spacing.xs,
    right: spacing.xs,
    width: GITHUB_BUTTON_SIZE,
    height: GITHUB_BUTTON_SIZE,
    borderRadius: radii.md,
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 1,
  },
  githubPressed: {backgroundColor: colors.iconButtonPress},
  memberText: {
    width: '100%',
    minWidth: 0,
    alignItems: 'center',
    gap: spacing.xs,
  },
  memberTextCompact: {width: '100%', minWidth: 0, alignItems: 'center'},
  memberName: {fontWeight: '600', textAlign: 'center'},
  memberEmailCompact: {fontSize: 11, lineHeight: 15},
  memberEmail: {color: colors.textMuted, textAlign: 'center', maxWidth: '100%'},
  correctorSection: {
    maxWidth: '100%',
    alignSelf: 'center',
    alignItems: 'center',
    gap: spacing.sm,
  },
  correctorLabel: {color: colors.textMuted, letterSpacing: 1},
  correctorCard: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: 12,
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.lg,
  },
  correctorText: {flexShrink: 1, gap: spacing.xs},
  teamCredit: {textAlign: 'center'},
});
