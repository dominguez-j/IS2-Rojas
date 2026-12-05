import {useState} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  FormActions,
  Text,
  TextField,
  spacing,
} from '@discordia/design-system';

import type {Channel} from '../../model/ServerModel';

type EditChannelContentProps = {
  channel: Channel;
  isSaving: boolean;
  onSave: (channelId: string, name: string, topic: string) => Promise<void>;
  testID?: string;
};

/**
 * Pestaña "Editar canal" de los ajustes: nombre y tema. Sigue el layout de
 * `EditServerContent` (columna centrada de 640px y acciones fijas fuera del
 * scroll para que "Guardar" quede al alcance aunque el teclado tape los campos).
 */
export function EditChannelContent({
  channel,
  isSaving,
  onSave,
  testID,
}: EditChannelContentProps) {
  const [name, setName] = useState(channel.name);
  const [topic, setTopic] = useState(channel.topic ?? '');
  // Valores con los que entró (o con los que quedó tras guardar): "Cancelar"
  // vuelve a ellos en vez de tirar todo lo escrito sin más.
  const [initial, setInitial] = useState({
    name: channel.name,
    topic: channel.topic ?? '',
  });

  const isValid = name.trim().length > 0;

  const handleSave = async () => {
    if (!isValid || isSaving) {
      return;
    }
    const nextName = name.trim();
    const nextTopic = topic.trim();
    await onSave(channel.id, nextName, nextTopic);
    setInitial({name: nextName, topic: nextTopic});
  };

  const handleCancel = () => {
    setName(initial.name);
    setTopic(initial.topic);
  };

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="channel-edit-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Editar canal
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Actualizá el nombre y el tema (la descripción que acompaña al canal).
        </Text>

        <TextField
          label="Nombre del canal"
          placeholder={channel.name}
          value={name}
          onChangeText={setName}
          hint="Campo obligatorio. Entre 1 y 100 caracteres."
          error={
            name.trim().length === 0
              ? 'El nombre no puede estar vacío'
              : undefined
          }
          editable={!isSaving}
          maxLength={100}
          testID="channel-name-input"
        />
        <TextField
          label="Tema del canal"
          placeholder="Tema del canal (opcional)"
          value={topic}
          onChangeText={setTopic}
          hint="Campo opcional. No más de 1024 caracteres."
          editable={!isSaving}
          maxLength={1024}
          multiline
          numberOfLines={3}
          testID="channel-topic-input"
        />
      </CustomScroll>

      <View style={styles.formActions}>
        <FormActions
          onSubmit={handleSave}
          onCancel={handleCancel}
          submitTitle={isSaving ? 'Guardando…' : 'Guardar cambios'}
          cancelTitle="Cancelar"
          submitTestID="save-channel-button"
          isSubmitting={isSaving}
          cancelable
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    maxWidth: 640,
    alignSelf: 'center',
    width: '100%',
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    padding: spacing.lg,
    paddingBottom: spacing.md,
  },
  formActions: {
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.lg,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
});
