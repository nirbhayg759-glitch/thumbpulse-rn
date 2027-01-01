import React, { useCallback, useEffect, useState } from 'react';
import {
  AppState,
  Modal,
  StatusBar,
  StyleSheet,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context';
import { AnalysisTab, LimitsTab, PrivacyTab, PulseTab } from './src/DashboardTabs';
import { EMPTY_DASHBOARD, TrackerNative } from './src/native';
import { COLORS, DashboardData, PermissionStatus, TabKey, TrackerSettings } from './src/types';

function ThumbPulseShell() {
  const insets = useSafeAreaInsets();
  const [tab, setTab] = useState<TabKey>('pulse');
  const [data, setData] = useState<DashboardData>(EMPTY_DASHBOARD);
  const [perms, setPerms] = useState<PermissionStatus>({
    usageAccess: false,
    accessibility: false,
    overlay: false,
    notifications: false,
  });
  const [showDisclosure, setShowDisclosure] = useState(false);

  const refresh = useCallback(async () => {
    try {
      const [p, d] = await Promise.all([
        TrackerNative.getPermissionStatus(),
        TrackerNative.getDashboardData(),
      ]);
      setPerms(p);
      setData(d);
    } catch {
      // Keep previous state cleanly on transient read errors
    }
  }, []);

  useEffect(() => {
    refresh();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') refresh();
    });
    const timer = setInterval(refresh, 15000);
    return () => {
      sub.remove();
      clearInterval(timer);
    };
  }, [refresh]);

  const handleSaveSettings = async (next: TrackerSettings) => {
    setData(prev => ({ ...prev, settings: next }));
    await TrackerNative.saveSettings(next);
  };

  const handleRequestAccessibility = () => {
    if (perms.accessibility) {
      TrackerNative.openAccessibilitySettings();
    } else {
      setShowDisclosure(true);
    }
  };

  const handleTestSwipe = async (plat: 'instagram' | 'youtube' | 'snapchat') => {
    await TrackerNative.recordTestSwipe(plat);
    await refresh();
  };

  const handleResetToday = async () => {
    await TrackerNative.resetToday();
    await refresh();
  };

  return (
    <SafeAreaView style={styles.root} edges={['top', 'left', 'right']}>
      <StatusBar barStyle="light-content" backgroundColor={COLORS.bg} />

      <View style={styles.body}>
        {tab === 'pulse' && (
          <PulseTab
            data={data}
            perms={perms}
            onRefresh={refresh}
            onOpenUsage={() => TrackerNative.openUsageAccessSettings()}
            onRequestAccessibility={handleRequestAccessibility}
            onGoAnalysis={() => setTab('analysis')}
          />
        )}
        {tab === 'analysis' && <AnalysisTab data={data} />}
        {tab === 'limits' && (
          <LimitsTab
            settings={data.settings}
            perms={perms}
            onSaveSettings={handleSaveSettings}
            onOpenOverlay={() => TrackerNative.openOverlaySettings()}
            onOpenNotifications={() => TrackerNative.openNotificationSettings()}
            onTestSwipe={handleTestSwipe}
            onResetToday={handleResetToday}
          />
        )}
        {tab === 'privacy' && (
          <PrivacyTab
            perms={perms}
            onOpenUsage={() => TrackerNative.openUsageAccessSettings()}
            onRequestAccessibility={handleRequestAccessibility}
            onOpenOverlay={() => TrackerNative.openOverlaySettings()}
            onOpenNotifications={() => TrackerNative.openNotificationSettings()}
            onOpenBattery={() => TrackerNative.openAppBatterySettings()}
          />
        )}
      </View>

      {/* Responsive Bottom Tab Bar with safe gesture/3-button inset */}
      <View style={[styles.tabBar, { paddingBottom: Math.max(10, insets.bottom) }]}>
        <NavItem label="Pulse" icon="◉" active={tab === 'pulse'} onPress={() => setTab('pulse')} />
        <NavItem label="Analysis" icon="◫" active={tab === 'analysis'} onPress={() => setTab('analysis')} />
        <NavItem label="Limits" icon="◈" active={tab === 'limits'} onPress={() => setTab('limits')} />
        <NavItem label="Privacy" icon="⛨" active={tab === 'privacy'} onPress={() => setTab('privacy')} />
      </View>

      {/* Play-Store-Compliant Prominent Disclosure Modal for AccessibilityService */}
      <Modal transparent animationType="fade" visible={showDisclosure} onRequestClose={() => setShowDisclosure(false)}>
        <View style={styles.modalBackdrop}>
          <View style={styles.modalCard}>
            <Text style={styles.modalTitle}>Allow Accessibility Tracking</Text>
            <Text style={styles.modalBody}>
              ThumbPulse requests Android&apos;s <Text style={styles.bold}>Accessibility Service</Text> solely to detect vertical video swipes inside:
            </Text>
            <Text style={styles.modalList}>
              • Instagram Reels{'\n'}
              • YouTube Shorts{'\n'}
              • Snapchat Spotlight
            </Text>
            <Text style={styles.modalSafe}>
              It runs 100% locally on your device. It does NOT read DMs, comments, passwords, or upload any data.
            </Text>
            <View style={styles.modalBtns}>
              <TouchableOpacity style={styles.modalCancel} onPress={() => setShowDisclosure(false)}>
                <Text style={styles.modalCancelText}>Not Now</Text>
              </TouchableOpacity>
              <TouchableOpacity
                style={styles.modalAgree}
                onPress={() => {
                  setShowDisclosure(false);
                  TrackerNative.openAccessibilitySettings();
                }}>
                <Text style={styles.modalAgreeText}>Continue</Text>
              </TouchableOpacity>
            </View>
          </View>
        </View>
      </Modal>
    </SafeAreaView>
  );
}

function NavItem({
  label,
  icon,
  active,
  onPress,
}: {
  label: string;
  icon: string;
  active: boolean;
  onPress: () => void;
}) {
  return (
    <TouchableOpacity style={styles.navItem} onPress={onPress} activeOpacity={0.7}>
      <Text style={[styles.navIcon, active && { color: COLORS.accent }]}>{icon}</Text>
      <Text style={[styles.navLbl, active && { color: COLORS.accent, fontWeight: '800' }]}>{label}</Text>
    </TouchableOpacity>
  );
}

export default function App() {
  return (
    <SafeAreaProvider>
      <ThumbPulseShell />
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: COLORS.bg },
  body: { flex: 1 },
  tabBar: {
    flexDirection: 'row',
    backgroundColor: '#0E131D',
    borderTopWidth: 1,
    borderTopColor: COLORS.border,
    paddingTop: 8,
  },
  navItem: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingVertical: 4 },
  navIcon: { fontSize: 18, color: COLORS.dim, marginBottom: 2 },
  navLbl: { fontSize: 11, color: COLORS.dim, fontWeight: '600' },
  modalBackdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.7)', justifyContent: 'center', padding: 20 },
  modalCard: { backgroundColor: COLORS.card, borderWidth: 1, borderColor: COLORS.border, borderRadius: 20, padding: 20 },
  modalTitle: { fontSize: 18, fontWeight: '900', color: COLORS.text, marginBottom: 10 },
  modalBody: { fontSize: 13.5, color: COLORS.muted, lineHeight: 20 },
  bold: { color: COLORS.text, fontWeight: '800' },
  modalList: { fontSize: 13.5, color: COLORS.text, fontWeight: '700', marginVertical: 10, lineHeight: 22 },
  modalSafe: { fontSize: 12.5, color: COLORS.safe, lineHeight: 18, marginBottom: 16 },
  modalBtns: { flexDirection: 'row', gap: 10 },
  modalCancel: { flex: 1, paddingVertical: 12, borderRadius: 12, borderWidth: 1, borderColor: COLORS.border, alignItems: 'center' },
  modalCancelText: { color: COLORS.muted, fontWeight: '700' },
  modalAgree: { flex: 1, paddingVertical: 12, borderRadius: 12, backgroundColor: COLORS.accent, alignItems: 'center' },
  modalAgreeText: { color: '#090C12', fontWeight: '900' },
});
