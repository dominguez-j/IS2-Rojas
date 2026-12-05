# Design system: componentes y patrones

Referencia del API público de `@discordia/design-system`. Describe lo que está
implementado hoy y dónde empezar antes de crear una pieza de interfaz nueva.
El punto de entrada y la lista efectiva de exports están en
`packages/design-system/src/index.ts`; los estilos compartidos viven en
`packages/design-system/src/tokens.ts`.

## Antes de crear interfaz

1. Busca aquí y en `packages/design-system/src/components` un componente o
   patrón que cubra la necesidad.
2. Revisa sus props y usos actuales. Reutiliza el componente cuando encaje; si
   solo le falta una capacidad transversal pequeña, considera extenderlo con
   props tipadas y valores por defecto.
3. Decide dónde debe vivir la pieza:
   - En `design-system` cuando su apariencia y comportamiento sean estables y
     reutilizables en distintas features.
   - En la feature cuando dependa de datos, reglas de negocio o interacción
     específica del dominio.
   - No la promociones solo porque aparezca en dos lugares: la abstracción
     compartida debe reducir duplicación significativa sin sumar configuración
     innecesaria.
4. Conserva la identidad visual existente y comprueba accesibilidad,
   responsive, plataformas y estados de interacción.
5. Para el flujo de diseño obligatorio de agentes, consulta
   [`.agents/skills/frontend-design-system/SKILL.md`](../.agents/skills/frontend-design-system/SKILL.md).

## Componentes públicos

### Estructura y superficies

| Componente | Uso | API / notas |
|---|---|---|
| `Screen` | Raíz de pantalla con área segura y fondo de la app. | `children`. Úsalo para pantallas completas, no para tarjetas internas. |
| `Card` | Superficie elevada para agrupar contenido relacionado. | `children`; aplica fondo `card`, padding y separación estándar. |
| `Brand` | Marca Discordia compacta (capibara + nombre) para encabezados de formularios o bienvenida. | `onPress?`, `accessibilityLabel?` (por defecto "Ir a la bienvenida"). Con `onPress` es un link tocable con feedback de presión; sin él, solo muestra la marca. La capibara es decorativa porque el nombre ya la anuncia. |
| `DiscordiaMascot` | Capibara de Discordia, la marca de la app (welcome, `Brand`, botón de inicio de la barra de servidores). | `size`, `style?`, `accessibilityLabel?`, `testID?`. Sin `accessibilityLabel` es decorativa; pasalo solo cuando la imagen no tenga un texto o botón que ya la nombre. |
| `Divider` | Separador horizontal con punto central, usado entre secciones. | Sin props. |
| `AuthScreenLayout` | Layout para pantallas de autenticación con Brand, Card, título, subtítulo y footer. | `title`, `subtitle`, `children?`, `footerText?`, `footerLinkText?`, `onFooterLinkPress?`, `extraFooter?`, `onBrandPress?` (hace tocable la marca; login y registro lo usan para volver a la welcome). Genera `scrollContent` centrado con `maxWidth: 420` y ajusta el inset del teclado en iOS para mantener accesibles los campos. |

### Overlays

| Componente | Uso | API / notas |
|---|---|---|
| `FormModal` | Overlay centrado con blur predeterminado, entrada fade y cierre. | `children`, `closeLabel`, `onClose?`, `blurred?` (default `true`), `testID?`. `blurred={false}` conserva el oscurecimiento pero elimina el desenfoque. En Android, Expo usa su fallback translúcido. |
| `ModalBackdrop` | Fondo compartido para modales con blur y oscurecimiento. | `accessibilityLabel`, `onPress?`, `blurred?` (default `true`), `dimOpacity?`, `testID?`. Usalo para que todos los modales compartan el mismo comportamiento y permitan desactivar el blur puntualmente. En Android, Expo usa su fallback translúcido. |
| `Popover` | Superficie emergente anclada a una vista y presentada en una capa modal superior al contenido. | `anchorRef`, `visible`, `onClose`, `accessibilityLabel`, `children`; `placement?` (`top`/`bottom`, default `bottom`), `alignment?` (`left`/`right`, default `left`), `testID?`. Se reposiciona dentro del viewport y cierra al tocar fuera. |
| `CloseButton` | Botón "✕" posicionado en la esquina superior derecha de una superficie propia (no usa `Popover`). | `onClose?`, `testID?`. |

### Texto, identidad e iconos

| Componente | Uso | API / notas |
|---|---|---|
| `Text` | Texto con jerarquía semántica y tipografía compartida. | `variant?` más las props nativas de texto. Variantes: `title`, `subtitle`, `body`, `muted`, `label`, `error`, `hint`, `success`, `link`, `button`. |
| `Avatar` | Foto o iniciales en una superficie circular. | `label`, `color?`, `size?`, `selected?`, `uri?`, `source?`, `crop?`, `ringColor?`, `testID?`. `source` es una imagen empaquetada con la app (`require`) y se usa solo si no hay `uri`. El recorte usa las coordenadas de user-service. En perfiles, usa el color semántico de presencia como anillo y mantenlo alineado con el indicador de actividad; reserva el blanco para estados seleccionados explícitos. |
| `StateAvatar` | Avatar con anillo e indicador superpuesto del mismo color de presencia. | Acepta las props de `Avatar` excepto `ringColor`, requiere `stateColor`; admite `indicatorTestID?`. Usa este componente cuando el avatar también muestre actividad. |
| `Icon` | Icono compartido por plataformas. | `name` (tipo `IconName`), `width?`/`height?` y `color?`; usa `iconSize` si no se indican dimensiones. En web renderiza con Iconify (`Icon.tsx`); en Android/iOS con la fuente MaterialIcons (`Icon.native.tsx`). |
| `PressableIcon` | Botón iconográfico animado con estados alternables y accesibilidad integrada. | `mainName`, `altName`, `toggle`, `mainTitle`, `altTitle`, `disabled`, `onPress?`, `hoverAnimated?`, `pressAnimated?`. | 

El catálogo vive en
`packages/design-system/src/components/icons/IconsMap.ts` y tiene **dos mapas
con la misma llave**:

- `iconsMap`: nombres Iconify que usa `Icon.tsx` (web).
- `nativeIconsMap`: glifos de `@expo/vector-icons/MaterialIcons` que usa
  `Icon.native.tsx` (Android/iOS). Está tipado con
  `satisfies Record<IconName, ComponentProps<typeof MaterialIcons>['name']>,
  así que un glifo inexistente rompe el typecheck.

Para agregar un icono: sumá la entrada en ambos mapas y ya queda disponible en
`Icon`/`PressableIcon` en las tres plataformas. No uses `@iconify/react` fuera
de `Icon.tsx`: React Native no sabe dibujar el `<svg>`/`<span>` que devuelve y
la app revienta. Si necesitás un icono que no está en MaterialIcons, extendé el
catálogo en vez de renderizar SVG a mano.

Iconos registrados actualmente: `home`, `menu`, `eye`, `eyeSlashed`,
`attachFile`, `send`, `emoji`, `microphone`, `microphoneOff`, `headphones`,
`headphonesOff`, `groups`, `search`, `channelText`, `channelAnnouncement`,
`channelVoice`, `person`, `personAdd`, `expandMore`, `chevronRight`, `arrowBack`, `add`,
`category`, `edit`, `delete`, `moreVert`, `moreHoriz`, `call`, `message`, `checkCircle`,
`errorOutline`, `close`, `logout` y `owner` (propietario del servidor: corona en web;
en native, `workspace-premium`, porque MaterialIcons no trae corona).

### Formularios y feedback

| Componente | Uso | API / notas |
|---|---|---|
| `TextField` | Campo controlado independiente con etiqueta, borde por estado, pista, error y soporte para contraseña. | Incluye `label`, `placeholder`, `value`, `onChangeText`, `testID`; acepta `hint?`, `error?`, `editable?`, `maxLength?`, props de teclado/autocomplete y `children?`. El borde es gris en reposo, acento mientras tiene el foco y rojo mientras hay error: al hacer click afuera el campo vuelve a gris (no queda pintado por estar validado). Con `maxLength` corta la escritura y muestra el contador junto al label (solo con texto; en campos `secureTextEntry` solo corta, para no delatar la longitud). El placeholder se dibuja con `InputPlaceholder` (una línea + `…`). |
| `InputPlaceholder` | Texto de placeholder superpuesto al input mientras está vacío, con `…` cuando no entra completo. | `text`, `style?` (replica padding/tipografía del input). Va dentro del contenedor con el mismo ancho y origen que el texto del input, no del shell con íconos al costado. El placeholder nativo queda transparente: es el que anuncia el lector de pantalla y el que consultan los tests con `getByPlaceholderText`. |
| `SearchField` | Cuadro de búsqueda de listas (miembros, conversaciones, roles) sin etiqueta: filtro, placeholder y borde de foco resueltos. | `value`, `onChangeText`, `placeholder` (a la vez texto del placeholder y etiqueta accesible), `onSubmitEditing?` (acción al presionar buscar/enter), `testID?` (el shell se expone como `{testID}-shell`), `accessibilityLabel?`, `style?` (margen externo: la columna angosta y la página ancha no comparten spacing). El alto lo toma el input (`minTouchTarget`), no el shell con padding: toda la caja es pulsable en mobile. Sin botón de limpiar: el filtro lo decide quien lo usa. |
| `FormControllerTextInput` | Adaptador de React Hook Form hacia `TextField`. | Genérico por tipo del formulario; requiere `control`, `name`, `testID`, `label`, `hint`, `placeholder`, `editable`, `autocomplete`; admite `onSubmitEditing?`, `secureTextEntry?` y `maxLength?` (corta la escritura; el contador no se muestra en campos de contraseña). |
| `FormControllerDropdownSelect` | Adaptador de React Hook Form hacia `DropdownSelect`. | Genérico por tipo de formulario; requiere `control`, `name`, `testID`, `label`, `hint`, `placeholder`, `options` (con `icon` e `iconColor` opcionales), `editable`; admite `searchable?`. |
| `FormControllerPasswordInputField` | Campo de contraseña conectado a React Hook Form. | Usa el mismo contrato de campo; admite `autocomplete?`, `maxLength?`, `passwordStrengthMeter?`, `passwordStrength?` y `passwordStrenghMeterLabel?`. |
| `FormActions` | Acciones alineadas de cancelar y enviar para formularios. | `onSubmit`, `submitTitle`, `submitTestID`; acepta `onCancel?`, `cancelable?`, `cancelTitle?`, `isSubmitting?`. Usa `PrimaryButton` y `SecondaryButton`. |
| `PrimaryButton` | Acción primaria con estado de carga y animación de presión. | `title`, `onPress`, `disabled?`, `loading?`, `testID?`, `accessibilityLabel?`. |
| `SecondaryButton` | Acción secundaria con estados hover/presión. | `title`, `onPress?`, `disabled?`, `accessibilityLabel?`, `textColor?`, `compact?` (ancho al contenido, objetivo táctil conservado). |
| `Switch` | Toggle animado estilo Discord (track que cambia a acento y thumb con spring) para prendé/apagar. | `value`, `onValueChange`, `disabled?`, `testID?`, `accessibilityLabel?`; renderiza `accessibilityRole="switch"` con `checked` y `disabled` en el estado de accesibilidad. |
| `FeedbackToast` | Toast temporal superpuesto en la parte superior, con color e icono semánticos y cierre manual. | `visible`, `message`, `onDismiss`, `tone?`, `durationMs?`, `testID?`; autocierre por duración configurada (default 4 segundos). Respeta el safe area. `ToastProvider` lo monta a nivel raíz para las pantallas; los modales montan una instancia local para quedar por encima. |
| `ToastProvider` | Provider raíz que monta un único `FeedbackToast` global para las pantallas. Dentro de un `Modal` hay que montar un `FeedbackToast` local: el portal del modal queda por encima del toast global (web: `zIndex` 9999; native: ventana separada). | `children`. Se compone en `apps/client/src/app/_layout.tsx`. |
| `useToast` | Hook para mostrar/ocultar toasts desde cualquier pantalla. | `showToast({message, tone?, durationMs?, testID?, onDismiss?})` y `hideToast()`. Debe usarse dentro de `ToastProvider`. |
| `Select` | Select nativo multiplataforma con búsqueda, accesibilidad y estilos consistentes. | `options`, `value`, `onChange`, `placeholder`, `label?`, `hint?`, `testID?`, `editable?`, `disabled?`, `error?`, `searchable?`; web usa `<select>` estilizado, native usa modal bottom sheet. |
| `DropdownSelect` | Select con dropdown personalizado multiplataforma, accesible y con soporte para iconos en opciones. | `options` (con `icon` e `iconColor` opcionales), `value`, `onValueChange`, `placeholder`, `label?`, `hint?`, `testID?`, `editable?`, `error?`, `isValid?`; el panel flota dentro del campo abierto hacia arriba (misma estructura que el selector de disponibilidad del perfil), accesible por teclado y ratón. |
| `FormControllerSelect` | Adaptador de React Hook Form hacia `Select`. | Genérico por tipo de formulario; requiere `control`, `name`, `testID`, `label`, `hint`, `placeholder`, `options`, `editable`; admite `searchable?`. |
| `PasswordStrengthMeter` | Fuerza de contraseña segmentada con etiqueta textual. | `level` (`empty`, `weak`, `medium`, `acceptable`, `strong`), `label`, `testID?`. |

En formularios con React Hook Form, prefiere los adaptadores compartidos en
lugar de volver a implementar validación visual, borde de foco, contador o
estados de error.

Todo input con placeholder (formularios, perfil, buscador de DMs, buscador de
emojis y el input del chat) muestra ese placeholder en **una sola línea con
`…`** cuando no entra completo, mediante `InputPlaceholder`: ningún input
deja el texto cortado a medio cortar ni lo parte en dos renglones.

### Componentes de usuario

| Componente | Uso | API / notas |
|---|---|---|
| `UserIdentityButton` | Botón con avatar, nombre, estado y presencia. | `name`, `status`, `avatarLabel`, `stateColor`, `accessibilityLabel`; admite `avatarColor?`, `avatarUri?`, `avatarCrop?`, `onPress?`, `selected?`, `dimmed?`, `secondaryStatus?`, `nameAccessory?` (elemento junto al nombre, p. ej. el ícono de propietario), `style?`, `testID?` y testIDs para subelementos. |
| `ReadOnlyField` | Campo de solo lectura con etiqueta y valor. | `label`, `children`, `testID?`. Genera testIDs automáticos `readonly-field-{label}` y `readonly-field-{label}-value`. |
| `UserFooter` | Footer de usuario con perfil y controles de audio (mute/deafen); si todavía no hay perfil, mantiene una entrada pulsable para abrirlo y cerrar sesión. | `profile` (`EditableUserProfile | CompactProfile | null`), `avatarUri`, `onPress`, `muted`, `deafened`, `onToggleMute`, `onToggleDeafen`. |
| `InlineEditField` | Campo editable inline con emoji picker en línea (mismo criterio que el chat: el panel se monta en el flujo del campo) y scroll. | `label`, `field`, `isEditing`, `value`, `onPress`, `onChangeText`, `onBlur`, `onEmojiSelect`, `emojiPickerOpen`, `onEmojiPickerOpenChange`; admite `multiline?`, `maxLength?`, `placeholder?`, `emptyPlaceholder?`. |
| `CustomStatus` | Estado personalizado editable con emoji picker, modos profile/field y bubble; en modo `field` el panel de emojis se abre en línea, bajo el campo. | `value`, `editable?`, `presentation?` (`profile`/`field`), `compact?`, `centered?`, `emptyLabel?`, `bubble?`, `onSave?`, `onDelete?`, `testID?`. |

### Emojis y desplazamiento

| Componente / helper | Uso | API / notas |
|---|---|---|
| `EmojiPickerButton` | Botón que despliega el selector de emojis y notifica la selección; la lógica del panel vive en `EmojiMenuContent`. **Por plataforma** (`.web.tsx` / `.native.tsx`): en web es un popup anclado sobre el botón, con cierre al tocar afuera y sin oscurecer la ventana; en native abre `bottomSheet` por defecto (panel inferior estilo teclado) o alterna el estado cuando recibe `presentation="inline"`, para que el caller monte el panel en el flujo inmediatamente debajo de la barra del input y el teclado se descarte. Al volver a enfocar el input, el caller cierra el panel; enfocar el buscador del panel no debe cerrarlo. |
| `EmojiMenuContent` | Contenido del selector (buscador, pestañas de categorías y grilla) sin contenedor flotante propio; lo aloja `EmojiPickerButton` o un caller que lo quiera en línea en su layout. | `onSelect`, `autoFocusSearch?` (default `false`), `onSearchFocus?`, `onSearchBlur?`, `style?`. |
| `EMOJI_CATALOG`, `searchEmojis`, `EMOJI_SEARCH_LIMIT` | Datos y búsqueda del catálogo completo. | **Internos**: viven en `packages/design-system/src/components/emoji/emojiCatalog.ts` y los usa `EmojiMenuContent`; el paquete **no** los exporta, así que no se pueden importar desde `@discordia/design-system` (tampoco el tipo `EmojiEntry`). Para la interfaz interactiva, usar `EmojiPickerButton` + `EmojiMenuContent`. |
| `CustomScroll` | Scroll multiplataforma con indicador personalizado que aparece al desbordarse el contenido. | Acepta props de `ScrollView` más `indicatorColor?`, `indicatorWidth?`, `contentSized?` para paneles con `maxHeight` cuyo contenido puede crecer hasta el límite, y `scrollRef?` (`RefObject<ScrollView>`) para manejar el scroll desde afuera (p. ej. auto-scroll durante un arrastre). Ajusta automáticamente el inset del teclado en iOS para mantener accesible el campo enfocado; Android usa el redimensionamiento global de la ventana. |
| `ScrollIndicator` | Pista y thumb personalizados para una vista desplazable existente. | Métricas `trackHeight`, `thumbFraction`, `thumbOffset`; admite `color?`, `indicatorWidth?` (default 8), `testID?` (genera `{testID}-thumb`), `onLayoutTrack?`, `onThumbDrag?`. |
| `useScrollIndicator` | Hook con métricas y handlers de scroll/layout para `ScrollIndicator`. | Úsalo al integrar el indicador en un control desplazable personalizado. |

El catálogo de emojis (`EMOJI_CATALOG`, `searchEmojis`, `EMOJI_SEARCH_LIMIT` y el
tipo `EmojiEntry`) es **interno**: vive en
`packages/design-system/src/components/emoji/emojiCatalog.ts`, lo usa
`EmojiMenuContent` y el paquete no lo exporta, así que no se puede importar
desde `@discordia/design-system`. Para la interfaz interactiva, usar
`EmojiPickerButton` + `EmojiMenuContent`.

### Helpers y hooks exportados

- `preserveFocusProps`: props para evitar que interacciones con popovers y
  elementos auxiliares roben el foco de un campo relacionado.
- `useInlineEditFocus`: hook que gestiona el foco compartido entre un input y
  un emoji picker. Devuelve handlers para `onFocus`/`onBlur` del input,
  `onOpenChange` del picker y `onSearchFocus`/`onSearchBlur` del buscador.

### Utilidades de usuario

| Utilidad | Uso |
|---|---|
| `useUserProfileViewModel` | Hook ViewModel para el perfil de usuario. Recibe un `UserProfileRepository` (o `null` si aún no se conoce el username para la URL del perfil) y devuelve estado y acciones (`userProfile`, `compactProfile`, `avatarUri`, `savedAvatarUri`, `savedStatusText`, `loadProfile`, `clearError`, `pickAvatar`, `saveProfile`, `saveStatusText`, `revertAvatar`, `revertStatusText`, `removeAvatar`, `recordActivity`). `ProfileProvider` lo comparte entre las vistas del perfil propio. |
| `CompactProfile` | Alias, descripción, estado, avatar, crop y color de fallback del perfil propio; el repositorio puede entregarlo desde almacenamiento local mientras consulta el perfil completo. |
| `EditableUserProfile` | Tipo `UserProfile`; los datos y la URL temporal del avatar vienen de users-service. |
| `SaveUserProfileInput` | Tipo para entrada de guardado de perfil. |
| `UserProfileRepository` | Interfaz del perfil propio: lectura, edición, carga y baja de avatar, presentación del intento y color de fallback. |
| `normalizeUserStatusText` | Normaliza texto de estado (trim + slice 64). |
| `normalizeUserAlias` | Recorta espacios exteriores y limita el alias a 22 caracteres; el backend valida entre 3 y 22. |
| `normalizeUserDescription` | Recorta espacios exteriores y limita la descripción a 2000 caracteres. |
| `isSupportedAvatarFormat` | Valida extensión/mime de avatar. |
| `avatarContentType` | Resuelve el MIME permitido y rechaza extensión y MIME incompatibles. |
| `AvatarSelectionValidator` | Validación opcional del Blob en `pickAvatarImage`, antes de preparar su vista previa. El perfil propio la provee desde su repositorio. |
| `isSupportedAvatarDimensions` | Valida un máximo de 8192 píxeles por lado y 15.000.000 en total para avatares de perfil. |
| `isSupportedAvatarSize` | Valida tamaño de avatar (1 a 5.000.000 bytes). |

### Convenciones de estilo

- **No usar `pointerEvents` como prop.** React Native Web deprecó
  `pointerEvents` en props de componentes. Usarlo en el estilo:
  `style={{pointerEvents: 'none'}}`. Usar `pointerEvents` como prop genera
  un warning en la consola de web.
- `AuthScreenLayoutProps`, `AvatarProps`, `CloseButtonProps`, `CustomScrollProps`,
  `CustomStatusProps`, `CompactProfile`, `EditableUserProfile`, `EmojiMenuContentProps`,
  `EmojiPickerButtonProps`, `FeedbackToastProps`, `FeedbackToastTone`,
  `FormModalProps`, `InlineEditFieldProps`, `ModalBackdropProps`, `PasswordStrength`,
  `PasswordStrengthMeterProps`, `PickedAvatarImage`, `PickAvatarImageResult`,
  `PopoverProps`, `StateAvatarProps`, `ReadOnlyFieldProps`, `SaveUserProfileInput`,
  `ScrollIndicatorMetrics`, `ScrollIndicatorProps`, `SearchFieldProps`,
  `SecondaryButtonProps`,
  `ShowToastOptions`, `TextFieldProps`, `UserProfileRepository`, `UserProfileViewModel`,
  `UserFooterProps`, `UserIdentityButtonProps`: tipos públicos de los componentes y
  utilidades correspondientes (la fuente de verdad es
  `packages/design-system/src/index.ts` y los `index.ts` de cada carpeta).

## Animaciones

Las animaciones usan `react-native-reanimated` (funcionan igual en web y
native). Antes de animar algo nuevo, reutilizá el patrón de la tabla que
corresponda en vez de inventar otra duración o transición.

| Caso | Animación | Dónde se usa |
| ---- | --------- | ------------ |
| Entrada de formularios y pantallas de auth | `entering={FadeInDown.duration(400)}` | `LoginForm`, `RegisterForm`, `ForgotPasswordForm`, `CreateServerForm`, `CreateCategoryForm`, botón de Google en `LoginScreen` |
| Pantalla de bienvenida | `FadeInDown.duration(500)` | `WelcomeScreen` |
| Contenido de modales | `FadeIn.duration(200)` | `FadeModal`, `UserProfileModal` |
| Paneles del home en layout compacto | Swipe: `SlideInRight`/`SlideInLeft` 220 ms; por controles: `FadeIn` 160 ms; salida `FadeOut` 120 ms | `HomeLayout` (detalle en `docs/architecture.md`) |
| Panel de emojis (native) | `SlideInDown.duration(180)`, salida `FadeOut.duration(120)` | `MessageEmojiPanel.native` |
| Presión de botones | `withSpring` (`damping: 15`, `stiffness: 300`) | `PrimaryButton`, `SecondaryButton` |
| Hover (web) | `withTiming` 150 ms | `SecondaryButton`, `PressableIcon` |

Reglas:

- Todo lo que forma parte de un mismo formulario entra con la misma
  animación. Si un elemento queda fuera del `Animated.View` del formulario
  (como el botón de Google del login), se envuelve con la misma `entering`
  para que no aparezca de golpe.
- Las salidas usan `FadeOut` corto (120 ms) para no demorar la navegación.
- Los toasts no se animan desde la feature: `FeedbackToast` ya tiene su
  propia transición y se muestra con `useToast`. Si el mensaje nace dentro de
  un `Modal`, se usa un `FeedbackToast` local en lugar del global.

## Tokens visuales

Importa tokens desde `@discordia/design-system`; evita duplicar valores
equivalentes con colores, espaciados o radios locales.

| Token | Valores |
|---|---|
| `colors` | `background`, `card`, `input`, `accent`, `accentText`, `danger`, `dangerSurface`, `success`, `successSurface`, `warning`, `pending`, `textPrimary`, `textMuted`, `placeholder`, `divider`, `overlay` (velo sobre imágenes), `backgroundTranslucent` (barras sobre contenido), estados de iconos y configuración de botón secundario. |
| `shadows` | `raised` (elemento arrastrado o menú flotante) y `subtle` (separación leve). |
| `spacing` | `xs` (4), `sm` (8), `md` (16), `lg` (24), `xl` (32). |
| `radii` | `sm` (4), `md` (8). |
| `fontSizes` | Escalas para `label`, `error`, `hint`, `body`, `input`, `brand`, `subtitle`, `title` y `button`. |
| `fontWeights` | `regular`, `medium`, `bold`. |
| `iconSize` | Dimensiones base de iconos. |
| `minTouchTarget` | Objetivo táctil mínimo compartido (44). |

## Ejemplo de importación

```tsx
import {
  AuthScreenLayout,
  Card,
  FormControllerTextInput,
  FormModal,
  PrimaryButton,
  Text,
  UserFooter,
  colors,
  spacing,
} from '@discordia/design-system';
```

El API exacto siempre lo determina el código fuente y los tipos exportados;
actualiza este catálogo cuando agregues, retires o cambies exports públicos.
