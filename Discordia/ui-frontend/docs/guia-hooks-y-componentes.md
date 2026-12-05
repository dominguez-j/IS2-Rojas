# Guía rápida de hooks y componentes

Esta guía resume las herramientas más habituales para construir vistas en el cliente universal de Discordia. Los ejemplos usan las dependencias declaradas en los `package.json` del monorepo: React, React Native, Expo Router, React Hook Form, Zod, Reanimated, Gesture Handler y Safe Area Context.

## Índice

[Hooks básicos de React](#hooks-basicos-de-react) · [Hooks de React Native](#hooks-de-react-native) · [Formularios y validación](#formularios-y-validacion) · [Navegación](#navegacion-con-expo-router) · [Animaciones](#animaciones-con-reanimated) · [Componentes de React Native](#componentes-de-react-native) · [Componentes de Expo](#componentes-de-expo-y-navegacion) · [Gestos](#gestos)

<a id="hooks-basicos-de-react"></a>
## Hooks básicos de React

### `useState`

Guarda un valor local de la vista. Una actualización vuelve a renderizar el componente.

```tsx
import {useState} from 'react';

const [isOpen, setIsOpen] = useState(false);

setIsOpen(true);
```

### `useEffect`

Ejecuta un efecto después del render. Se usa para sincronizar la vista con algo externo, como una suscripción. La función de retorno limpia el efecto.

```tsx
import {useEffect} from 'react';

useEffect(() => {
  const subscription = events.subscribe(handleEvent);
  return () => subscription.unsubscribe();
}, [events]);
```

No conviene declarar el callback del efecto como `async`. Para cargar datos, se puede crear una función interna:

```tsx
useEffect(() => {
  let cancelled = false;

  async function load() {
    const result = await repository.listServers();
    if (!cancelled) setServers(result);
  }

  void load();
  return () => {
    cancelled = true;
  };
}, [repository]);
```

### `useMemo`

Conserva el resultado de un cálculo mientras no cambien sus dependencias. También es útil para construir una dependencia una sola vez dentro de una ruta.

```tsx
import {useMemo} from 'react';

const repository = useMemo(
  () => new HttpServerRepository(apiClient),
  [apiClient],
);
```

No hace falta usarlo para cálculos pequeños o valores constantes.

### `useCallback`

Conserva la referencia de una función mientras sus dependencias no cambien. Resulta útil en ViewModels y al pasar callbacks a componentes memorizados.

```tsx
import {useCallback} from 'react';

const selectServer = useCallback((serverId: string) => {
  setActiveServerId(serverId);
}, []);
```

### `useRef`

Guarda un valor mutable que persiste entre renders sin provocar un render nuevo. También permite acceder a una referencia visual.

```tsx
import {useRef} from 'react';
import {TextInput} from 'react-native';

const inputRef = useRef<TextInput>(null);

inputRef.current?.focus();
```

Para bloquear envíos duplicados sin esperar otro render:

```tsx
const requestInFlight = useRef(false);

if (requestInFlight.current) return;
requestInFlight.current = true;
```

### `useContext`

Lee un contexto compartido por componentes superiores. En este proyecto, el ejemplo principal es la sesión.

```tsx
import {useAuth} from '@discordia/auth';

const {status, apiClient, signOut} = useAuth();
```

### `useReducer`

Agrupa cambios de estado relacionados. Es útil cuando una pantalla tiene varios eventos y transiciones.

```tsx
import {useReducer} from 'react';

type State = {status: 'idle' | 'loading' | 'error'};
type Action = {type: 'submit'} | {type: 'fail'};

function reducer(state: State, action: Action): State {
  if (action.type === 'submit') return {status: 'loading'};
  if (action.type === 'fail') return {status: 'error'};
  return state;
}

const [state, dispatch] = useReducer(reducer, {status: 'idle'});
```

<a id="hooks-de-react-native"></a>
## Hooks de React Native

### `useWindowDimensions`

Devuelve el tamaño actual de la ventana y se actualiza al rotar el dispositivo o redimensionar el navegador. Sirve para elegir una disposición compacta sin consultar `Platform.OS`.

```tsx
import {useWindowDimensions} from 'react-native';

const {width} = useWindowDimensions();
const isCompact = width < 768;
```

### `useSafeAreaInsets`

Obtiene los espacios seguros del dispositivo para evitar cámaras, barras y gestos del sistema.

```tsx
import {useSafeAreaInsets} from 'react-native-safe-area-context';

const insets = useSafeAreaInsets();

return <View style={{paddingTop: insets.top}} />;
```

<a id="formularios-y-validacion"></a>
## Formularios y validación

### `useForm`

Es el hook principal de React Hook Form. Administra valores, errores, validación y estado de envío.

```tsx
import {zodResolver} from '@hookform/resolvers/zod';
import {useForm} from 'react-hook-form';

const {
  control,
  handleSubmit,
  formState: {errors, isSubmitting},
} = useForm<CreateServerForm>({
  resolver: zodResolver(CreateServerFormSchema),
  defaultValues: {name: '', description: ''},
});
```

`handleSubmit` valida antes de ejecutar el callback. `isSubmitting` permanece activo hasta que termina la promesa del envío.

```tsx
const submit = handleSubmit(async data => {
  await repository.createServer(data.name);
});
```

### `Controller`

Conecta un componente controlado de React Native con React Hook Form. Es la opción habitual para `TextInput` y componentes del design system.

```tsx
import {Controller} from 'react-hook-form';
import {TextInput} from 'react-native';

<Controller
  control={control}
  name="name"
  render={({field, fieldState}) => (
    <TextInput
      value={field.value}
      onChangeText={field.onChange}
      onBlur={field.onBlur}
      accessibilityHint={fieldState.error?.message}
    />
  )}
/>
```

### `useController`

Ofrece la misma conexión que `Controller`, pero como hook. Sirve para crear campos reutilizables.

```tsx
import {useController} from 'react-hook-form';

const {field, fieldState} = useController({control, name: 'name'});

return (
  <TextInput
    value={field.value}
    onChangeText={field.onChange}
    accessibilityHint={fieldState.error?.message}
  />
);
```

### `useWatch`

Observa campos concretos sin suscribirse a todos los cambios del formulario.

```tsx
import {useWatch} from 'react-hook-form';

const name = useWatch({control, name: 'name'});
const remaining = 100 - name.length;
```

### Esquemas de Zod

Zod define reglas de validación y genera el tipo TypeScript desde el mismo esquema.

```tsx
import {z} from 'zod';

export const ServerSchema = z.object({
  name: z.string().trim().min(1, 'Ingresá un nombre.').max(100),
  description: z.string().trim().max(1024).optional(),
});

export type ServerForm = z.infer<typeof ServerSchema>;
```

Conviene definir `defaultValues` en `useForm`. De esa forma, los inputs son controlados desde el primer render y Zod recibe strings en lugar de `undefined`.

<a id="navegacion-con-expo-router"></a>
## Navegación con Expo Router

### `useRouter`

Permite navegar desde un evento. `push` agrega una pantalla al historial, `replace` reemplaza la actual y `back` vuelve a la anterior.

```tsx
import {useRouter} from 'expo-router';

const router = useRouter();

router.push('/create-server');
router.replace('/home');
router.back();
```

### `useLocalSearchParams`

Lee parámetros dinámicos de una ruta y valores de query string.

```tsx
import {useLocalSearchParams} from 'expo-router';

const {serverId} = useLocalSearchParams<{serverId: string}>();
```

### `usePathname`

Devuelve el path actual. Puede utilizarse para marcar una sección como activa.

```tsx
import {usePathname} from 'expo-router';

const pathname = usePathname();
const isHome = pathname === '/home';
```

<a id="animaciones-con-reanimated"></a>
## Animaciones con Reanimated

### `useSharedValue`

Mantiene un valor usado por una animación sin renderizar nuevamente el componente.

```tsx
import {useSharedValue, withSpring} from 'react-native-reanimated';

const scale = useSharedValue(1);

scale.value = withSpring(0.96);
```

### `useAnimatedStyle`

Convierte shared values en estilos animados.

```tsx
import Animated, {useAnimatedStyle} from 'react-native-reanimated';

const animatedStyle = useAnimatedStyle(() => ({
  transform: [{scale: scale.value}],
}));

return <Animated.View style={animatedStyle} />;
```

Para entradas y salidas sencillas se pueden usar transiciones preparadas:

```tsx
import Animated, {FadeInDown, FadeOut} from 'react-native-reanimated';

<Animated.View entering={FadeInDown.duration(300)} exiting={FadeOut} />
```

<a id="componentes-de-react-native"></a>
## Componentes de React Native

### `View` y `Text`

`View` organiza contenido y reemplaza a elementos web como `div`. Todo texto visible debe estar dentro de `Text`.

```tsx
import {Text, View} from 'react-native';

<View style={{gap: 8}}>
  <Text>Servidor</Text>
  <Text>Canal general</Text>
</View>
```

### `Pressable`

Representa una superficie interactiva y expone estados como `pressed` y eventos de hover en web.

```tsx
import {Pressable, Text} from 'react-native';

<Pressable
  accessibilityRole="button"
  onPress={onCreate}
  style={({pressed}) => ({opacity: pressed ? 0.7 : 1})}>
  <Text>Crear</Text>
</Pressable>
```

### `TextInput`

Recibe texto del usuario. En formularios conviene envolverlo con `Controller` o usar un campo del design system.

```tsx
import {TextInput} from 'react-native';

<TextInput
  value={name}
  onChangeText={setName}
  editable={!isSubmitting}
  placeholder="Nombre del servidor"
/>
```

#### Inputs que crecen con el contenido

Para que un campo multilínea crezca con lo que se escribe se usa
`onContentSizeChange`, pero en Android la medición es
`compoundPaddingTop + layout.height + compoundPaddingBottom`: **depende del
padding del propio input**. Si el estilo (padding, `lineHeight` o
`textAlignVertical`) cambia en función de la altura medida, se cierra un
bucle: medición → nuevo estilo → nueva medición, y el placeholder tiembla sin
que nadie toque nada.

Reglas:

- El estilo del input **no** depende de la medición; solo cambia la altura de
  la caja.
- El tope máximo se aplica al dibujar, no al estado: si el estado se acota,
  `scrollEnabled` deja de activarse y el texto se corta.
- En web `onContentSizeChange` mide `scrollHeight`, que nunca baja de la altura
  actual de la caja: al borrar no llega ningún evento y la caja no se achica.
  Cuando el valor confirmado se acorta se re-mide imperativamente (bajar la
  caja al mínimo, leer la altura real, restaurar la visible) en vez de esperar
  al evento; en native la re-medición es nula porque el evento sí trae el
  encogido.
- La referencia en el proyecto es `MessageInput`
  (`apps/client/src/features/server/view/MessageInput.tsx`), con su test en
  `apps/client/src/features/server/__tests__/MessageInput.test.tsx`. Las
  constantes y la normalización viven en `view/messageInputHeight.ts` y la
  re-medición por plataforma en `view/remeasureMessageInput.ts` (+ `.web.ts`).

### `ScrollView`

Renderiza contenido desplazable de tamaño acotado. No conviene para listas muy largas porque monta todos sus hijos.

```tsx
import {ScrollView} from 'react-native';

<ScrollView contentContainerStyle={{padding: 16}}>
  {content}
</ScrollView>
```

### `FlatList`

Renderiza listas largas de forma virtualizada. Es la opción habitual para mensajes, servidores o conversaciones.

```tsx
import {FlatList, Text} from 'react-native';

<FlatList
  data={servers}
  keyExtractor={server => server.id}
  renderItem={({item}) => <Text>{item.name}</Text>}
/>
```

### `Image`

Muestra imágenes locales o remotas. Siempre debe declarar su tamaño mediante estilos.

```tsx
import {Image} from 'react-native';

<Image
  source={{uri: avatarUrl}}
  style={{width: 40, height: 40, borderRadius: 20}}
/>
```

### `ActivityIndicator`

Comunica una espera breve, por ejemplo mientras se envía un formulario.

```tsx
import {ActivityIndicator} from 'react-native';

return isLoading ? <ActivityIndicator /> : <Content />;
```

### Ajuste del teclado

El layout raíz (`apps/client/src/app/_layout.tsx`) conserva el área de la
aplicación dentro de los límites del sistema cuando aparece el teclado:

- **Android** usa `softwareKeyboardLayoutMode: "resize"` en
  `apps/client/app.json` y `KeyboardAvoidingView` con `behavior="height"` en
  el layout raíz. El sistema reduce el área de la ventana y el layout limita su
  altura disponible sin desplazar la ventana por encima de la barra de estado.
- **iOS** usa `KeyboardAvoidingView` con `behavior="padding"`.
- **Web** no aplica ajuste de teclado nativo.

Un cambio en `softwareKeyboardLayoutMode` requiere regenerar y reinstalar la
app nativa para que se aplique en Android.

En el composer mobile, `HomeLayout` compensa el inset inferior de safe area
mientras el teclado está visible para que el campo quede junto al teclado, sin
un espacio de navegación reservado detrás de este. Mantener esta compensación
condicionada a mobile y al ciclo `keyboardDidShow`/`keyboardDidHide`; no aplicar
un desplazamiento negativo permanente ni usar `pan` en Android, porque puede
mover la ventana sobre la barra de estado.

### Selector de emojis y teclado mobile

- En el chat mobile, el botón usa `EmojiPickerButton` con
  `presentation="inline"` y `MessageEmojiPanel` se monta después de la barra
  del input. Así el panel reemplaza al teclado y aparece debajo del campo, sin
  superponerse sobre el composer; el área de mensajes usa el espacio restante.
- `EmojiPickerButton` descarta el teclado del sistema al abrir `inline` o
  `bottomSheet`. Si el usuario vuelve a enfocar el campo del mensaje, se cierra
  el panel; el foco del buscador de emojis debe dejarlo abierto.
- No cambiar el chat a un popover o modal independiente para mostrar el picker:
  conservar el panel en el flujo evita que cubra el campo y mantiene el área
  útil predecible en pantallas mobile.
- En web el selector del chat sigue siendo un popup; no aplicar allí los
  ajustes nativos de teclado o safe area.

### `Modal`

Muestra contenido por encima de la pantalla actual. Para flujos completos, como crear un servidor, suele ser preferible una ruta de Expo Router.

```tsx
import {Modal, View} from 'react-native';

<Modal visible={isOpen} transparent onRequestClose={close}>
  <View>{content}</View>
</Modal>
```

#### Altura de la tarjeta en native

En native `flex: 1` equivale a `flexBasis: 0` y le gana al `height` cuando el
padre tiene alto automático: la tarjeta colapsa y queda solo con su padding, sin
contenido. En web (react-native-web) se resuelve con `flexBasis: auto`, así que
el mismo código se ve bien en el navegador y roto en el dispositivo.

```tsx
<View style={[styles.card, {maxHeight: Math.min(height * 0.85, 600)}]}>
  <ScrollView style={{flexShrink: 1}}>{content}</ScrollView>
</View>
```

- La tarjeta crece con su contenido y se limita con `maxHeight` en **px**
  (calculado con `useWindowDimensions`); `overflow: 'hidden'` respeta el radio
  redondeado.
- El `ScrollView` lleva `flexShrink: 1`: RN no encoge por defecto
  (`flexShrink: 0`), sin eso el contenido largo desborda la tarjeta en vez de
  hacer scroll dentro de ella.
- Le pasó a `PublicProfileModal` (`flex: 1`): el modal se veía oscuro y enorme,
  y cualquier toque lo cerraba porque el toque caía en el backdrop.

<a id="componentes-de-expo-y-navegacion"></a>
## Componentes de Expo y navegación

### `SafeAreaView`

Protege el contenido de los bordes físicos del dispositivo. Se importa desde Safe Area Context.

```tsx
import {SafeAreaView} from 'react-native-safe-area-context';

<SafeAreaView style={{flex: 1}}>{children}</SafeAreaView>
```

### `Link`

Navega declarativamente y funciona como enlace en web.

```tsx
import {Link} from 'expo-router';

<Link href="/register">Crear cuenta</Link>
```

### `Stack`

Configura las pantallas y sus opciones desde el layout de Expo Router.

```tsx
import {Stack} from 'expo-router';

export default function Layout() {
  return <Stack screenOptions={{headerShown: false}} />;
}
```

### `StatusBar`

Configura el aspecto de la barra de estado en mobile.

```tsx
import {StatusBar} from 'expo-status-bar';

<StatusBar style="light" />
```

Antes de crear botones, cards, campos o textos desde cero, conviene revisar `@discordia/design-system`. Reutilizar esos componentes mantiene colores, espaciado, accesibilidad y comportamiento consistentes entre web y mobile.

<a id="gestos"></a>
## Gestos

### `GestureDetector`

Gesture Handler permite reconocer gestos más complejos que un toque. `GestureDetector` envuelve la vista y recibe un gesto configurado.

```tsx
import {Gesture, GestureDetector} from 'react-native-gesture-handler';

const longPress = Gesture.LongPress().onEnd(() => {
  openActions();
});

<GestureDetector gesture={longPress}>
  <Animated.View>{content}</Animated.View>
</GestureDetector>
```

Para un botón común alcanza con `Pressable`. Gesture Handler resulta más apropiado para arrastrar, deslizar, hacer zoom o combinar gestos.

### Arrastrar manteniendo apretado

`Gesture.Pan().activateAfterLongPress(ms)` activa el arrastre recién después de mantener apretado sin soltar, sin necesitar un `LongPress` separado. Es el patrón de `DragDropSurface.native` para reordenar canales y categorías: el callback corre en JS (`.runOnJS(true)`) porque mide vistas y actualiza estado, y el contenedor del gesto no debe scrollear mientras se arrastra (se desactiva `scrollEnabled` y el auto-scroll lo maneja el provider).
