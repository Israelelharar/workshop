// react-native-gesture-handler comes along with expo-router, only for its "JS stack", which this app does not use.
// Its C++ files have names so long that Windows refuses to build them, so its native half stays out of the app.
module.exports = { dependencies: { 'react-native-gesture-handler': { platforms: { android: null, ios: null } } } };
