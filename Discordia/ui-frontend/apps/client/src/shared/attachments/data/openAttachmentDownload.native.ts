import {Linking} from 'react-native';

export async function openAttachmentDownload(url: string): Promise<void> {
  await Linking.openURL(url);
}
