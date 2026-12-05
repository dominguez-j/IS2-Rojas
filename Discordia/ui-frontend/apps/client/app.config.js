module.exports = ({config}) => {
  if (process.env.EXPO_PUBLIC_ANDROID_PUSH_ENABLED === 'false') return config;
  return {
    ...config,
    android: {
      ...config.android,
      googleServicesFile:
        process.env.GOOGLE_SERVICES_JSON || './google-services.json',
    },
    plugins: [...(config.plugins ?? []), 'expo-notifications'],
  };
};
