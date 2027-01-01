import React, { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  AppState,
  ScrollView,
  StatusBar,
  StyleSheet,
  Switch,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context';
import { DoomNative, EMPTY_DASHBOARD } from './src/native';
import {
  DashboardData,
  PermissionStatus,
  PlatformKey,
  TabKey,
  THEME,
  TrackerSettings,
  formatDuration,
  formatHour,
} from './src/types';

function DoomScrollShell() {
  const insets = useSafeAreaInsets();
  const [tab, setTab] = useState<TabKey>('today');
  const [data, setData] = useState<DashboardData>(EMPTY_DASHBOARD);
  const [perms, setPerms] = useState<PermissionStatus>({
    usageAccess: false,
    accessibility: false,
    overlay: false,
    notifications: false,
  });
  const [selectedDayIdx, setSelectedDayIdx] = useState(6);

  const refresh = useCallback(async () => {
    try {
      const [p, d] = await Promise.all([DoomNative.getPermissions(), DoomNative.getDashboard()]);
      setPerms(p);
      setData(d);
    } catch {
      // Keep last valid state cleanly
    }
  }, []);

  useEffect(() => {
    refresh();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') refresh();
    });
    const timer = setInterval(refresh, 8000);
    return () => {
      sub.remove();
      clearInterval(timer);
    };
  }, [refresh]);

  const updateSettings = async (next: TrackerSettings) => {
    setData(prev => ({ ...prev, settings: next }));
    await DoomNative.saveSettings(next);
  };

  const stepLimit = (delta: number) => {
    const next = Math.max(5, Math.min(500, data.settings.dailyLimitTotal + delta));
    updateSettings({ ...data.settings, dailyLimitTotal: next });
  };

  // One-tap sequential helper: always takes the user to the NEXT missing permission
  const setupComplete = perms.usageAccess && perms.accessibility && perms.overlay;
  const isTrackingActive = perms.accessibility;

  const progress = Math.min(1, data.totalReels / Math.max(1, data.settings.dailyLimitTotal));
  const overLimit = data.totalReels > data.settings.dailyLimitTotal;
  const barColor = overLimit ? THEME.red : progress >= 0.8 ? THEME.amber : THEME.blue;

  const weekMax = Math.max(10, ...data.week.map(d => d.total));
  const activeDay = data.week[selectedDayIdx] ?? data.week[data.week.length - 1];

  const platforms: Array<{ key: PlatformKey; name: string; color: string; count: number; ms: number }> = [
    { key: 'instagram', name: 'Instagram', color: THEME.ig, count: data.instagramReels, ms: data.instagramScreenMs },
    { key: 'youtube', name: 'YouTube', color: THEME.yt, count: data.youtubeReels, ms: data.youtubeScreenMs },
    { key: 'facebook', name: 'Facebook', color: THEME.fb, count: data.facebookReels, ms: data.facebookScreenMs },
    { key: 'snapchat', name: 'Snapchat', color: THEME.snap, count: data.snapchatReels, ms: data.snapchatScreenMs },
  ];

  return (
    <SafeAreaView style={styles.root} edges={['top', 'left', 'right']}>
      <StatusBar barStyle="dark-content" backgroundColor={THEME.bg} />

      {/* Minimal Header */}
      <View style={styles.header}>
        <View>
          <Text style={styles.brand}>DoomScroll</Text>
          <Text style={styles.brandSub}>Reels &amp; Screen Time Analysis</Text>
        </View>
        <View style={[styles.statusPill, { backgroundColor: isTrackingActive ? THEME.greenSoft : THEME.amberSoft }]}>
          <View style={[styles.statusDot, { backgroundColor: isTrackingActive ? THEME.green : THEME.amber }]} />
          <Text style={[styles.statusText, { color: isTrackingActive ? THEME.green : THEME.amber }]}>
            {isTrackingActive ? 'Active' : 'Setup'}
          </Text>
        </View>
      </View>

      <ScrollView
        style={styles.flex}
        contentContainerStyle={[styles.scroll, { paddingBottom: insets.bottom + 90 }]}
        showsVerticalScrollIndicator={false}>
        {tab === 'today' ? (
          <>
            {/* Ultra-simple 1-tap Setup Banner (disappears automatically once ON!) */}
            {!setupComplete && (
              <View style={styles.setupCard}>
                <Text style={styles.setupTitle}>Quick Setup ({[perms.usageAccess, perms.accessibility, perms.overlay].filter(Boolean).length}/3)</Text>
                <Text style={styles.setupSub}>Android requires tapping Allow once for each toggle:</Text>
                <SetupStep num="1" label="Screen Time Access" done={perms.usageAccess} onPress={() => DoomNative.openUsage()} />
                <SetupStep num="2" label="Reel Swipe Counter" done={perms.accessibility} onPress={() => DoomNative.openAccessibility()} />
                <SetupStep num="3" label="Live Side Counter" done={perms.overlay} onPress={() => DoomNative.openOverlay()} />
              </View>
            )}

            {/* Calm Minimal Hero Card */}
            <View style={styles.card}>
              <View style={styles.rowBetween}>
                <Text style={styles.eyebrow}>TODAY</Text>
                <Text style={styles.screenPill}>{formatDuration(data.totalScreenMs)} screen time</Text>
              </View>

              <View style={styles.heroRow}>
                <Text style={styles.heroNumber}>{data.totalReels}</Text>
                <Text style={styles.heroUnit}>reels</Text>
              </View>

              <View style={styles.progressTrack}>
                <View style={[styles.progressFill, { width: `${Math.round(progress * 100)}%`, backgroundColor: barColor }]} />
              </View>

              <View style={[styles.rowBetween, { marginTop: 10 }]}>
                <Text style={styles.metaText}>Goal: {data.settings.dailyLimitTotal} / day</Text>
                <Text style={styles.metaText}>
                  {data.peakHour >= 0 ? `Peak: ${formatHour(data.peakHour)}` : 'No peak yet'}
                </Text>
              </View>
            </View>

            {/* Clean Single Card with 4 Platforms */}
            <Text style={styles.sectionLabel}>By Platform</Text>
            <View style={styles.listCard}>
              {platforms.map((p, idx) => (
                <View key={p.key}>
                  <View style={styles.platRow}>
                    <View style={styles.platLeft}>
                      <View style={[styles.platDot, { backgroundColor: p.color }]} />
                      <View>
                        <Text style={styles.platName}>{p.name}</Text>
                        <Text style={styles.platTime}>{formatDuration(p.ms)}</Text>
                      </View>
                    </View>
                    <View style={styles.platRight}>
                      <Text style={styles.platCount}>{p.count}</Text>
                      <Text style={styles.platUnit}>reels</Text>
                    </View>
                  </View>
                  {idx < platforms.length - 1 && <View style={styles.divider} />}
                </View>
              ))}
            </View>

            {/* Simple 7-Day Chart */}
            <Text style={styles.sectionLabel}>Last 7 Days</Text>
            <View style={styles.card}>
              <View style={styles.chartRow}>
                {data.week.map((day, idx) => {
                  const sel = idx === selectedDayIdx;
                  const pct = (day.total / weekMax) * 100;
                  return (
                    <TouchableOpacity
                      key={day.date}
                      style={styles.barCol}
                      onPress={() => setSelectedDayIdx(idx)}
                      activeOpacity={0.7}>
                      <Text style={[styles.barNum, sel && { color: THEME.ink, fontWeight: '700' }]}>{day.total}</Text>
                      <View style={styles.barTrack}>
                        <View
                          style={[
                            styles.barFill,
                            {
                              height: day.total > 0 ? `${Math.max(8, pct)}%` : '0%',
                              backgroundColor: sel ? THEME.blue : '#CBD5E1',
                            },
                          ]}
                        />
                      </View>
                      <Text style={[styles.barLbl, sel && { color: THEME.ink, fontWeight: '700' }]}>
                        {day.label === 'Today' ? 'Now' : day.label}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </View>
              {activeDay && (
                <View style={styles.daySummary}>
                  <Text style={styles.daySummaryTitle}>
                    {activeDay.label} · {activeDay.total} reels · {formatDuration(activeDay.screenMs)}
                  </Text>
                  <Text style={styles.daySummarySub}>
                    IG {activeDay.instagram}  ·  YT {activeDay.youtube}  ·  FB {activeDay.facebook}  ·  Snap {activeDay.snapchat}
                  </Text>
                </View>
              )}
            </View>
          </>
        ) : (
          <>
            {/* Permissions */}
            <Text style={styles.sectionLabel}>Permissions</Text>
            <View style={styles.listCard}>
              <SettingPermRow title="Screen Time Access" sub="Reads IG, YT, FB & Snap time" ok={perms.usageAccess} onPress={() => DoomNative.openUsage()} />
              <View style={styles.divider} />
              <SettingPermRow title="Reel Swipe Counter" sub="Counts vertical reels locally" ok={perms.accessibility} onPress={() => DoomNative.openAccessibility()} />
              <View style={styles.divider} />
              <SettingPermRow title="Live Side Counter" sub="Floating count edge badge" ok={perms.overlay} onPress={() => DoomNative.openOverlay()} />
              <View style={styles.divider} />
              <SettingPermRow
                title="Limit Notifications"
                sub="Alerts at daily goal"
                ok={perms.notifications}
                onPress={async () => {
                  await DoomNative.requestNotificationsPopup();
                  refresh();
                }}
              />
            </View>

            {/* Controls */}
            <Text style={styles.sectionLabel}>Daily Controls</Text>
            <View style={styles.listCard}>
              <View style={styles.controlRow}>
                <View>
                  <Text style={styles.rowTitle}>Daily Reel Limit</Text>
                  <Text style={styles.rowSub}>Target cap across all 4 apps</Text>
                </View>
                <View style={styles.stepper}>
                  <TouchableOpacity style={styles.stepBtn} onPress={() => stepLimit(-5)}>
                    <Text style={styles.stepTxt}>−</Text>
                  </TouchableOpacity>
                  <Text style={styles.stepVal}>{data.settings.dailyLimitTotal}</Text>
                  <TouchableOpacity style={styles.stepBtn} onPress={() => stepLimit(5)}>
                    <Text style={styles.stepTxt}>+</Text>
                  </TouchableOpacity>
                </View>
              </View>
              <View style={styles.divider} />
              <View style={styles.controlRow}>
                <View style={{ flex: 1, paddingRight: 10 }}>
                  <Text style={styles.rowTitle}>Side Counter Badge</Text>
                  <Text style={styles.rowSub}>Shows count on screen edge inside IG/YT/FB/Snap</Text>
                </View>
                <Switch
                  value={data.settings.floatingPillEnabled}
                  onValueChange={v => {
                    if (v && !perms.overlay) DoomNative.openOverlay();
                    updateSettings({ ...data.settings, floatingPillEnabled: v });
                  }}
                  trackColor={{ false: '#D1D5DB', true: THEME.blue }}
                  thumbColor="#FFFFFF"
                />
              </View>
              <View style={styles.divider} />
              <View style={styles.controlRow}>
                <View style={{ flex: 1, paddingRight: 10 }}>
                  <Text style={styles.rowTitle}>Limit Alert Notification</Text>
                  <Text style={styles.rowSub}>Gentle nudge when limit is reached</Text>
                </View>
                <Switch
                  value={data.settings.alertsEnabled}
                  onValueChange={async v => {
                    if (v && !perms.notifications) await DoomNative.requestNotificationsPopup();
                    updateSettings({ ...data.settings, alertsEnabled: v });
                  }}
                  trackColor={{ false: '#D1D5DB', true: THEME.blue }}
                  thumbColor="#FFFFFF"
                />
              </View>
            </View>

            {/* Quick Helpers */}
            <Text style={styles.sectionLabel}>Helpers</Text>
            <View style={styles.listCard}>
              <TouchableOpacity style={styles.simpleActionRow} onPress={() => DoomNative.openBattery()}>
                <Text style={styles.rowTitle}>Keep Running in Background</Text>
                <Text style={styles.actionLink}>Battery ›</Text>
              </TouchableOpacity>
              <View style={styles.divider} />
              <TouchableOpacity
                style={styles.simpleActionRow}
                onPress={async () => {
                  await DoomNative.testSwipe('instagram');
                  refresh();
                }}>
                <Text style={styles.rowTitle}>Test Side Counter &amp; Roast (+1 IG)</Text>
                <Text style={styles.actionLink}>Roast ›</Text>
              </TouchableOpacity>
              <View style={styles.divider} />
              <TouchableOpacity
                style={styles.simpleActionRow}
                onPress={() =>
                  Alert.alert('Reset Today?', "Sets today's count back to 0.", [
                    { text: 'Cancel', style: 'cancel' },
                    {
                      text: 'Reset',
                      style: 'destructive',
                      onPress: async () => {
                        await DoomNative.resetToday();
                        refresh();
                      },
                    },
                  ])
                }>
                <Text style={[styles.rowTitle, { color: THEME.red }]}>Reset Today&apos;s Count</Text>
                <Text style={[styles.actionLink, { color: THEME.red }]}>Reset</Text>
              </TouchableOpacity>
            </View>

            <Text style={styles.privacyFoot}>
              100% offline. Only vertical scroll swipes inside Instagram, YouTube, Facebook &amp; Snapchat are counted — never chats or passwords.{'\n'}
              DoomScroll v2.0.0
            </Text>
          </>
        )}
      </ScrollView>

      {/* Clean 2-Tab Light Bottom Bar */}
      <View style={[styles.tabBar, { paddingBottom: Math.max(10, insets.bottom) }]}>
        <TouchableOpacity style={styles.tabBtn} onPress={() => setTab('today')} activeOpacity={0.7}>
          <Text style={[styles.tabTxt, tab === 'today' && styles.tabTxtActive]}>Today</Text>
          {tab === 'today' && <View style={styles.tabIndicator} />}
        </TouchableOpacity>
        <TouchableOpacity style={styles.tabBtn} onPress={() => setTab('settings')} activeOpacity={0.7}>
          <Text style={[styles.tabTxt, tab === 'settings' && styles.tabTxtActive]}>Settings</Text>
          {tab === 'settings' && <View style={styles.tabIndicator} />}
        </TouchableOpacity>
      </View>
    </SafeAreaView>
  );
}

function SetupStep({ num, label, done, onPress }: { num: string; label: string; done: boolean; onPress: () => void }) {
  return (
    <TouchableOpacity
      style={[styles.stepRow, done && styles.stepRowDone]}
      onPress={onPress}
      activeOpacity={0.75}>
      <View style={[styles.stepCircle, done && { backgroundColor: THEME.green }]}>
        <Text style={styles.stepCircleTxt}>{done ? '✓' : num}</Text>
      </View>
      <Text style={[styles.stepLabel, done && { color: THEME.green }]}>{label}</Text>
      <Text style={[styles.stepAction, done && { color: THEME.green }]}>{done ? 'Done' : 'Allow ›'}</Text>
    </TouchableOpacity>
  );
}

function SettingPermRow({ title, sub, ok, onPress }: { title: string; sub: string; ok: boolean; onPress: () => void }) {
  return (
    <TouchableOpacity style={styles.controlRow} onPress={onPress} activeOpacity={0.7}>
      <View style={{ flex: 1, paddingRight: 10 }}>
        <Text style={styles.rowTitle}>{title}</Text>
        <Text style={styles.rowSub}>{sub}</Text>
      </View>
      <View style={[styles.permTag, { backgroundColor: ok ? THEME.greenSoft : THEME.blueSoft }]}>
        <Text style={[styles.permTagTxt, { color: ok ? THEME.green : THEME.blue }]}>{ok ? 'ON' : 'Allow'}</Text>
      </View>
    </TouchableOpacity>
  );
}

export default function App() {
  return (
    <SafeAreaProvider>
      <DoomScrollShell />
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: THEME.bg },
  flex: { flex: 1 },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 20,
    paddingTop: 10,
    paddingBottom: 12,
  },
  brand: { fontSize: 24, fontWeight: '800', color: THEME.ink, letterSpacing: -0.6 },
  brandSub: { fontSize: 12, color: THEME.muted, marginTop: 1 },
  statusPill: { flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: 11, paddingVertical: 6, borderRadius: 999 },
  statusDot: { width: 7, height: 7, borderRadius: 999 },
  statusText: { fontSize: 12, fontWeight: '700' },
  scroll: { paddingHorizontal: 18, paddingTop: 4 },
  setupCard: {
    backgroundColor: THEME.card,
    borderRadius: 20,
    padding: 16,
    borderWidth: 1,
    borderColor: '#DBEAFE',
    marginBottom: 14,
  },
  setupTitle: { fontSize: 15, fontWeight: '800', color: THEME.ink },
  setupSub: { fontSize: 12, color: THEME.muted, marginTop: 2, marginBottom: 10 },
  stepRow: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: THEME.bg,
    borderRadius: 12,
    paddingHorizontal: 12,
    paddingVertical: 11,
    marginTop: 7,
  },
  stepRowDone: { backgroundColor: THEME.greenSoft },
  stepCircle: { width: 22, height: 22, borderRadius: 999, backgroundColor: THEME.blue, alignItems: 'center', justifyContent: 'center', marginRight: 10 },
  stepCircleTxt: { color: '#FFFFFF', fontSize: 12, fontWeight: '800' },
  stepLabel: { flex: 1, fontSize: 13.5, fontWeight: '600', color: THEME.ink },
  stepAction: { fontSize: 12.5, fontWeight: '700', color: THEME.blue },
  card: {
    backgroundColor: THEME.card,
    borderRadius: 22,
    padding: 18,
    borderWidth: 1,
    borderColor: THEME.border,
    marginBottom: 14,
  },
  listCard: {
    backgroundColor: THEME.card,
    borderRadius: 20,
    paddingHorizontal: 16,
    borderWidth: 1,
    borderColor: THEME.border,
    marginBottom: 14,
  },
  rowBetween: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  eyebrow: { fontSize: 11, fontWeight: '700', color: THEME.subtle, letterSpacing: 1 },
  screenPill: { fontSize: 12, fontWeight: '600', color: THEME.ink, backgroundColor: THEME.bg, paddingHorizontal: 10, paddingVertical: 4, borderRadius: 999 },
  heroRow: { flexDirection: 'row', alignItems: 'baseline', marginTop: 10, marginBottom: 14 },
  heroNumber: { fontSize: 60, fontWeight: '800', color: THEME.ink, letterSpacing: -2.2, lineHeight: 64 },
  heroUnit: { fontSize: 17, fontWeight: '600', color: THEME.muted, marginLeft: 8 },
  progressTrack: { height: 8, backgroundColor: THEME.track, borderRadius: 999, overflow: 'hidden' },
  progressFill: { height: '100%', borderRadius: 999 },
  metaText: { fontSize: 12, color: THEME.muted, fontWeight: '500' },
  sectionLabel: { fontSize: 12, fontWeight: '700', color: THEME.muted, letterSpacing: 0.4, marginLeft: 4, marginBottom: 8, marginTop: 4 },
  platRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingVertical: 14 },
  platLeft: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  platDot: { width: 11, height: 11, borderRadius: 999 },
  platName: { fontSize: 15, fontWeight: '700', color: THEME.ink },
  platTime: { fontSize: 12, color: THEME.muted, marginTop: 1 },
  platRight: { flexDirection: 'row', alignItems: 'baseline', gap: 4 },
  platCount: { fontSize: 22, fontWeight: '800', color: THEME.ink },
  platUnit: { fontSize: 11.5, color: THEME.subtle, fontWeight: '500' },
  divider: { height: 1, backgroundColor: THEME.border },
  chartRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-end', height: 132 },
  barCol: { flex: 1, alignItems: 'center' },
  barNum: { fontSize: 10.5, color: THEME.subtle, marginBottom: 4, fontWeight: '500' },
  barTrack: { width: 20, height: 88, borderRadius: 7, backgroundColor: THEME.track, justifyContent: 'flex-end', overflow: 'hidden' },
  barFill: { width: '100%', borderRadius: 7 },
  barLbl: { fontSize: 10.5, color: THEME.muted, marginTop: 6 },
  daySummary: { marginTop: 14, backgroundColor: THEME.bg, borderRadius: 12, padding: 12 },
  daySummaryTitle: { fontSize: 13, fontWeight: '700', color: THEME.ink },
  daySummarySub: { fontSize: 11.5, color: THEME.muted, marginTop: 3 },
  controlRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingVertical: 14 },
  simpleActionRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingVertical: 15 },
  rowTitle: { fontSize: 14.5, fontWeight: '600', color: THEME.ink },
  rowSub: { fontSize: 11.5, color: THEME.muted, marginTop: 2 },
  actionLink: { fontSize: 13, fontWeight: '700', color: THEME.blue },
  permTag: { paddingHorizontal: 12, paddingVertical: 6, borderRadius: 999 },
  permTagTxt: { fontSize: 12, fontWeight: '700' },
  stepper: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  stepBtn: { width: 32, height: 32, borderRadius: 10, backgroundColor: THEME.bg, borderWidth: 1, borderColor: THEME.border, alignItems: 'center', justifyContent: 'center' },
  stepTxt: { fontSize: 18, fontWeight: '700', color: THEME.ink },
  stepVal: { minWidth: 32, textAlign: 'center', fontSize: 16, fontWeight: '800', color: THEME.ink },
  privacyFoot: { textAlign: 'center', fontSize: 11.5, color: THEME.subtle, lineHeight: 18, marginTop: 6, marginBottom: 10, paddingHorizontal: 12 },
  tabBar: {
    flexDirection: 'row',
    backgroundColor: THEME.card,
    borderTopWidth: 1,
    borderTopColor: THEME.border,
    paddingTop: 10,
  },
  tabBtn: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingVertical: 4 },
  tabTxt: { fontSize: 14, fontWeight: '600', color: THEME.subtle },
  tabTxtActive: { color: THEME.ink, fontWeight: '800' },
  tabIndicator: { width: 22, height: 3, borderRadius: 999, backgroundColor: THEME.blue, marginTop: 5 },
});
