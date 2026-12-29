import React from 'react';
import {NativeModules, ScrollView, StyleSheet, View} from 'react-native';
import {Button, Text} from 'react-native-paper';
import Clipboard from '@react-native-clipboard/clipboard';
import {useFocusEffect} from '@react-navigation/native';
import {useTranslation} from 'react-i18next';

const {GamepadManager} = NativeModules;

function UsbLogScreen() {
  const {t} = useTranslation();
  const [log, setLog] = React.useState('');
  const scrollRef = React.useRef<ScrollView>(null);

  const refresh = React.useCallback(async () => {
    try {
      const result = await GamepadManager.getUsbLog();
      setLog(result ?? '');
    } catch {
      setLog('');
    }
  }, []);

  useFocusEffect(
    React.useCallback(() => {
      refresh();
      const timer = setInterval(refresh, 2000);
      return () => clearInterval(timer);
    }, [refresh]),
  );

  const copy = React.useCallback(() => {
    Clipboard.setString(log);
  }, [log]);

  const clear = React.useCallback(async () => {
    await GamepadManager.clearUsbLog();
    refresh();
  }, [refresh]);

  return (
    <View style={styles.container}>
      <View style={styles.buttons}>
        <Button mode="outlined" onPress={refresh}>
          {t('ControllerSelectRefresh')}
        </Button>
        <Button mode="outlined" onPress={copy}>
          {t('UsbLogCopy')}
        </Button>
        <Button mode="outlined" onPress={clear}>
          {t('UsbLogClear')}
        </Button>
      </View>
      <ScrollView
        ref={scrollRef}
        style={styles.scroll}
        onContentSizeChange={() => scrollRef.current?.scrollToEnd()}>
        <Text selectable style={styles.logText}>
          {log || t('UsbLogEmpty')}
        </Text>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    padding: 16,
  },
  buttons: {
    flexDirection: 'row',
    gap: 8,
    marginBottom: 12,
  },
  scroll: {
    flex: 1,
  },
  logText: {
    fontFamily: 'monospace',
    fontSize: 11,
    lineHeight: 15,
  },
});

export default UsbLogScreen;
