import {Pressable, View} from 'react-native';
import ReanimatedColorPicker, {
  HueSlider,
  Panel1,
} from 'reanimated-color-picker';

import {Text} from '@discordia/design-system';

import {styles} from '../UserProfileModal.styles';

type ProfileColorFieldProps = {
  color: string;
  draftColor: string;
  open: boolean;
  onOpen: () => void;
  onDraftChange: (color: string) => void;
  onConfirm: () => void;
  onCancel: () => void;
};

export function ProfileColorField({
  color,
  draftColor,
  open,
  onOpen,
  onDraftChange,
  onConfirm,
  onCancel,
}: ProfileColorFieldProps) {
  return (
    <View style={styles.colorField}>
      <Text variant="label">Color de avatar sin foto</Text>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Elegir color del avatar"
        accessibilityState={{expanded: open}}
        onPress={open ? onCancel : onOpen}
        style={styles.colorTrigger}>
        <View
          style={[styles.colorSwatch, {backgroundColor: color}]}
          testID="profile-color-swatch"
        />
        <Text variant="body">Elegir color</Text>
      </Pressable>
      <Text variant="muted">
        Elegí el color que se verá cuando no tengas foto.
      </Text>
      {open ? (
        <View testID="profile-color-dialog">
          <View style={styles.colorDialog} testID="profile-color-dialog-card">
            <Text variant="title">Color del avatar</Text>
            <View style={styles.colorDialogPreview}>
              <View
                style={[
                  styles.colorPreviewSwatch,
                  {backgroundColor: draftColor},
                ]}
                testID="profile-color-preview"
              />
              <Text variant="body">Vista previa</Text>
            </View>
            <ReanimatedColorPicker
              value={color}
              onChangeJS={({hex}) => onDraftChange(hex.toUpperCase())}
              colorAnnouncementFormat="hex"
              boundedThumb
              thumbSize={20}
              style={styles.colorPicker}>
              <Panel1 style={styles.colorPanel} />
              <HueSlider style={styles.colorHueSlider} />
            </ReanimatedColorPicker>
            <View style={styles.colorDialogActions}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Cancelar color"
                onPress={onCancel}
                style={styles.colorCancelButton}>
                <Text variant="button">Cancelar</Text>
              </Pressable>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Confirmar color"
                onPress={onConfirm}
                style={styles.colorConfirmButton}>
                <Text variant="button" style={styles.colorConfirmText}>
                  Confirmar
                </Text>
              </Pressable>
            </View>
          </View>
        </View>
      ) : null}
    </View>
  );
}
