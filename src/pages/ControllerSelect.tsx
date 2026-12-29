import React from 'react';
import {NativeModules, ScrollView, StyleSheet, View} from 'react-native';
import {Button, List, Text} from 'react-native-paper';
import {useFocusEffect} from '@react-navigation/native';
import {useTranslation} from 'react-i18next';

const {GamepadManager} = NativeModules;

type ControllerEntry = {
  key: string;
  label: string;
  kind: string;
};

function ControllerSelectScreen() {
  const {t} = useTranslation();
  const [selected, setSelected] = React.useState('');
  const [controllers, setControllers] = React.useState<ControllerEntry[]>([]);

  const refresh = React.useCallback(async () => {
    try {
      const result = await GamepadManager.getConnectedControllers();
      setSelected(result?.selected ?? '');
      setControllers(result?.controllers ?? []);
    } catch {
      setControllers([]);
    }
  }, []);

  useFocusEffect(
    React.useCallback(() => {
      refresh();
      const timer = setInterval(refresh, 2000);
      return () => clearInterval(timer);
    }, [refresh]),
  );

  const choose = React.useCallback(
    (key: string) => {
      GamepadManager.setSelectedController(key);
      setSelected(key);
    },
    [],
  );

  const selectedMissing =
    selected !== '' && !controllers.some(c => c.key === selected);

  return (
    <ScrollView contentContainerStyle={styles.content}>
      <Text variant="bodyMedium" style={styles.description}>
        {t('ControllerSelectDescription')}
      </Text>

      <List.Item
        title={t('ControllerSelectAuto')}
        description={t('ControllerSelectAutoDescription')}
        left={props => (
          <List.Icon
            {...props}
            icon={selected === '' ? 'radiobox-marked' : 'radiobox-blank'}
          />
        )}
        onPress={() => choose('')}
      />

      {controllers.map(controller => (
        <List.Item
          key={controller.key}
          title={controller.label}
          description={
            controller.kind === 'usb'
              ? t('ControllerSelectUsb')
              : t('ControllerSelectNative')
          }
          left={props => (
            <List.Icon
              {...props}
              icon={
                selected === controller.key
                  ? 'radiobox-marked'
                  : 'radiobox-blank'
              }
            />
          )}
          onPress={() => choose(controller.key)}
        />
      ))}

      {controllers.length === 0 && (
        <Text variant="bodyMedium" style={styles.empty}>
          {t('ControllerSelectEmpty')}
        </Text>
      )}

      {selectedMissing && (
        <Text variant="bodyMedium" style={styles.empty}>
          {t('ControllerSelectMissing')}
        </Text>
      )}

      <View style={styles.refreshRow}>
        <Button mode="outlined" onPress={refresh}>
          {t('ControllerSelectRefresh')}
        </Button>
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  content: {
    padding: 16,
  },
  description: {
    marginBottom: 12,
  },
  empty: {
    marginTop: 16,
    opacity: 0.7,
  },
  refreshRow: {
    marginTop: 24,
    alignItems: 'flex-start',
  },
});

export default ControllerSelectScreen;
