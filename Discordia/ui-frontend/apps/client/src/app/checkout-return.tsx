import {Redirect, useLocalSearchParams, useRouter} from 'expo-router';
import {useEffect} from 'react';
import {Platform, StyleSheet, View} from 'react-native';

import {
  DiscordiaMascot,
  PrimaryButton,
  Screen,
  SecondaryButton,
  Text,
  spacing,
} from '@discordia/design-system';

/** Parámetros que agrega Mercado Pago a la vuelta (`external_reference`, `status`, …). */
function returnParams(
  params: Record<string, string | string[] | undefined>,
): Record<string, string> {
  return Object.fromEntries(
    Object.entries(params).filter(
      (entry): entry is [string, string] => typeof entry[1] === 'string',
    ),
  );
}

/**
 * Vuelta del checkout de Mercado Pago iniciado desde la app mobile. El checkout corre en el
 * navegador del celular, así que esta página reabre la app en la pantalla de puntos con
 * `discordia://points`; la app cierra el navegador y consulta el estado de la compra. Si el
 * navegador no abre la app solo (algunos lo bloquean sin un toque), queda el botón.
 */
export default function CheckoutReturnRoute() {
  const router = useRouter();
  const params = returnParams(useLocalSearchParams());
  const query = new URLSearchParams(params).toString();
  const appUrl = `discordia://points${query ? `?${query}` : ''}`;
  const points = {pathname: '/points', params} as const;

  useEffect(() => {
    if (Platform.OS === 'web') window.location.replace(appUrl);
  }, [appUrl]);

  // Dentro de la app (deep link directo a esta ruta) se va a la pantalla de puntos.
  if (Platform.OS !== 'web') return <Redirect href={points} />;

  return (
    <Screen>
      <View style={styles.content} testID="checkout-return">
        <DiscordiaMascot size={72} />
        <Text variant="title" style={styles.center}>
          Volvé a Discordia
        </Text>
        <Text variant="body" style={styles.center}>
          Terminaste el pago. Abrí la app para ver tus puntos.
        </Text>
        <View style={styles.actions}>
          <PrimaryButton
            title="Abrir Discordia"
            onPress={() => window.location.assign(appUrl)}
          />
          <SecondaryButton
            title="Seguir en la web"
            onPress={() => router.replace(points)}
          />
        </View>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  content: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.md,
    padding: spacing.lg,
    maxWidth: 420,
    width: '100%',
    alignSelf: 'center',
  },
  center: {textAlign: 'center'},
  actions: {gap: spacing.sm, width: '100%'},
});
