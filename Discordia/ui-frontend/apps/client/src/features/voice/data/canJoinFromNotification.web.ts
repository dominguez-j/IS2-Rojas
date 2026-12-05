export async function canJoinFromNotification(): Promise<boolean> {
  try {
    const microphone = await navigator.permissions.query({
      name: 'microphone' as PermissionName,
    });
    return microphone.state === 'granted';
  } catch {
    return false;
  }
}
