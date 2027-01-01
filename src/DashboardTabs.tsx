import React, { useState } from 'react';
import {
  Alert,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';
import {
  COLORS,
  DashboardData,
  PermissionStatus,
  TrackerSettings,
  formatDuration,
  formatHourLabel,
  formatThumbDistance,
  getStatusMeta,
} from './types';

interface PulseProps {
  data: DashboardData;
  perms: PermissionStatus;
  onRefresh: () => void;
  onOpenUsage: () => void;
  onRequestAccessibility: () => void;
  onGoAnalysis: () => void;
}

export function PulseTab({
  data,
  perms,
  onRefresh,
  onOpenUsage,
  onRequestAccessibility,
  onGoAnalysis,
}: PulseProps) {
  const { settings } = data;
  const status = getStatusMeta(data.totalReels, settings.dailyLimitTotal);
  const progress = Math.min(1, data.totalReels / Math.max(1, settings.dailyLimitTotal));

  const igShare = data.totalReels > 0 ? Math.round((data.instagramReels / data.totalReels) * 100) : 0;
  const ytShare = data.totalReels > 0 ? Math.round((data.youtubeReels / data.totalReels) * 100) : 0;
  const snapShare = data.totalReels > 0 ? Math.max(0, 100 - igShare - ytShare) : 0;

  const missingCore = !perms.usageAccess || !perms.accessibility;

  return (
    <ScrollView contentContainerStyle={styles.scrollContent} showsVerticalScrollIndicator={false}>
      {/* Header */}
      <View style={styles.headerRow}>
        <View>
          <Text style={styles.brand}>ThumbPulse</Text>
          <Text style={styles.subtitle}>Doomscroll Analytics · On-Device</Text>
        </View>
        <TouchableOpacity style={styles.refreshBtn} onPress={onRefresh} activeOpacity={0.75}>
          <Text style={styles.refreshText}>↻ Refresh</Text>
        </TouchableOpacity>
      </View>

      {/* Setup Banner when permissions aren't enabled yet */}
      {missingCore && (
        <View style={styles.setupCard}>
          <Text style={styles.setupTitle}>Finish 2-Step Tracking Setup</Text>
          <Text style={styles.setupSub}>
            Enable these Android toggles so ThumbPulse can count Reels/Shorts/Spotlight swipes and exact screen time locally.
          </Text>
          <View style={styles.setupBtns}>
            <TouchableOpacity
              style={[styles.setupChip, perms.usageAccess && styles.setupChipDone]}
              onPress={onOpenUsage}>
              <Text style={[styles.setupChipText, perms.usageAccess && styles.setupChipTextDone]}>
                {perms.usageAccess ? '✓ Usage Access ON' : '1. Enable Usage Access'}
              </Text>
            </TouchableOpacity>
            <TouchableOpacity
              style={[styles.setupChip, perms.accessibility && styles.setupChipDone]}
              onPress={onRequestAccessibility}>
              <Text style={[styles.setupChipText, perms.accessibility && styles.setupChipTextDone]}>
                {perms.accessibility ? '✓ Reel Counter ON' : '2. Enable Reel Counter'}
              </Text>
            </TouchableOpacity>
          </View>
        </View>
      )}

      {/* Hero Today Counter */}
      <View style={styles.heroCard}>
        <View style={styles.heroTop}>
          <Text style={styles.heroLabel}>TODAY&apos;S SHORT-VIDEO COUNT</Text>
          <View style={[styles.statusBadge, { backgroundColor: status.bg }]}>
            <Text style={[styles.statusText, { color: status.color }]}>{status.label}</Text>
          </View>
        </View>

        <View style={styles.heroCountRow}>
          <Text style={styles.heroNumber}>{data.totalReels}</Text>
          <Text style={styles.heroGoal}> / {settings.dailyLimitTotal} limit</Text>
        </View>
        <Text style={styles.heroNote}>{status.note}</Text>

        <View style={styles.progressTrack}>
          <View style={[styles.progressFill, { width: `${Math.round(progress * 100)}%`, backgroundColor: status.color }]} />
        </View>

        <View style={styles.miniStatsRow}>
          <View style={styles.miniStatBox}>
            <Text style={styles.miniStatVal}>{formatDuration(data.totalScreenMs)}</Text>
            <Text style={styles.miniStatLbl}>Screen Time</Text>
          </View>
          <View style={styles.miniStatBox}>
            <Text style={styles.miniStatVal}>{formatThumbDistance(data.thumbMeters)}</Text>
            <Text style={styles.miniStatLbl}>Thumb Scrolled</Text>
          </View>
          <View style={styles.miniStatBox}>
            <Text style={styles.miniStatVal}>{data.longestBinge}</Text>
            <Text style={styles.miniStatLbl}>Longest Binge</Text>
          </View>
        </View>
      </View>

      {/* Stacked Platform Split Bar */}
      <View style={styles.card}>
        <View style={styles.rowBetween}>
          <Text style={styles.cardTitle}>Platform Split</Text>
          <TouchableOpacity onPress={onGoAnalysis}>
            <Text style={styles.linkText}>Deep Analysis ›</Text>
          </TouchableOpacity>
        </View>
        <View style={styles.splitBar}>
          {data.totalReels === 0 ? (
            <View style={{ flex: 1, backgroundColor: COLORS.cardAlt }} />
          ) : (
            <>
              {data.instagramReels > 0 && <View style={{ flex: data.instagramReels, backgroundColor: COLORS.ig }} />}
              {data.youtubeReels > 0 && <View style={{ flex: data.youtubeReels, backgroundColor: COLORS.yt }} />}
              {data.snapchatReels > 0 && <View style={{ flex: data.snapchatReels, backgroundColor: COLORS.snap }} />}
            </>
          )}
        </View>
        <View style={styles.legendRow}>
          <LegendDot color={COLORS.ig} label={`IG ${igShare}%`} />
          <LegendDot color={COLORS.yt} label={`YT ${ytShare}%`} />
          <LegendDot color={COLORS.snap} label={`Snap ${snapShare}%`} />
        </View>
      </View>

      {/* Separate Per-Platform Breakdown Cards */}
      <Text style={styles.sectionHeading}>Breakdown by Platform</Text>
      <PlatformCard
        name="Instagram Reels"
        tag="IG"
        accent={COLORS.ig}
        badgeBg={COLORS.igSoft}
        badgeText={COLORS.ig}
        count={data.instagramReels}
        limit={settings.limitInstagram}
        screenMs={data.instagramScreenMs}
        opens={data.instagramOpens}
        sharePct={igShare}
      />
      <PlatformCard
        name="YouTube Shorts"
        tag="YT"
        accent={COLORS.yt}
        badgeBg={COLORS.ytSoft}
        badgeText={COLORS.yt}
        count={data.youtubeReels}
        limit={settings.limitYoutube}
        screenMs={data.youtubeScreenMs}
        opens={data.youtubeOpens}
        sharePct={ytShare}
      />
      <PlatformCard
        name="Snapchat Spotlight"
        tag="SN"
        accent={COLORS.snap}
        badgeBg={COLORS.snap}
        badgeText="#111827"
        count={data.snapchatReels}
        limit={settings.limitSnapchat}
        screenMs={data.snapchatScreenMs}
        opens={data.snapchatOpens}
        sharePct={snapShare}
      />

      {/* Peak Hour Quick Card */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Peak Doomscroll Window</Text>
        <Text style={styles.peakText}>
          {data.peakHour >= 0
            ? `${formatHourLabel(data.peakHour)} · ${data.peakHourCount} reels`
            : 'Scroll data will appear here once tracking starts.'}
        </Text>
      </View>
    </ScrollView>
  );
}

function LegendDot({ color, label }: { color: string; label: string }) {
  return (
    <View style={styles.legendItem}>
      <View style={[styles.dot, { backgroundColor: color }]} />
      <Text style={styles.legendText}>{label}</Text>
    </View>
  );
}

function PlatformCard({
  name,
  tag,
  accent,
  badgeBg,
  badgeText,
  count,
  limit,
  screenMs,
  opens,
  sharePct,
}: {
  name: string;
  tag: string;
  accent: string;
  badgeBg: string;
  badgeText: string;
  count: number;
  limit: number;
  screenMs: number;
  opens: number;
  sharePct: number;
}) {
  const ratio = Math.min(1, count / Math.max(1, limit));
  const avgSec = count > 0 && screenMs > 0 ? Math.round(screenMs / 1000 / count) : 0;

  return (
    <View style={[styles.platCard, { borderLeftColor: accent }]}>
      <View style={styles.rowBetween}>
        <View style={styles.platHeaderLeft}>
          <View style={[styles.platBadge, { backgroundColor: badgeBg }]}>
            <Text style={[styles.platBadgeText, { color: badgeText }]}>{tag}</Text>
          </View>
          <View>
            <Text style={styles.platName}>{name}</Text>
            <Text style={styles.platSub}>
              {formatDuration(screenMs)} screen · {opens} opens · {sharePct}% share
            </Text>
          </View>
        </View>
        <View style={styles.platCountCol}>
          <Text style={styles.platCount}>{count}</Text>
          <Text style={styles.platLimit}>of {limit}</Text>
        </View>
      </View>
      <View style={[styles.progressTrack, { marginTop: 10, marginBottom: 6 }]}>
        <View style={[styles.progressFill, { width: `${Math.round(ratio * 100)}%`, backgroundColor: accent }]} />
      </View>
      <Text style={styles.platFooter}>
        {count > limit
          ? `Over daily limit by ${count - limit} reels`
          : `${Math.max(0, limit - count)} left today`}
        {avgSec > 0 ? ` · ~${avgSec}s/open avg` : ''}
      </Text>
    </View>
  );
}

/* ─────────────────────────── ANALYSIS TAB ─────────────────────────── */
export function AnalysisTab({ data }: { data: DashboardData }) {
  const [selectedDayIdx, setSelectedDayIdx] = useState(Math.max(0, data.week.length - 1));
  const weekMax = Math.max(10, ...data.week.map(d => d.total));
  const hourMax = Math.max(5, ...data.hourlyCombined);
  const selectedDay = data.week[selectedDayIdx] || data.week[data.week.length - 1];

  const weekScreenIg = data.week.reduce((s, d) => s + d.igMs, 0);
  const weekScreenYt = data.week.reduce((s, d) => s + d.ytMs, 0);
  const weekScreenSnap = data.week.reduce((s, d) => s + d.snapMs, 0);
  const weekScreenTotal = weekScreenIg + weekScreenYt + weekScreenSnap;
  const avgDailyReels = Math.round(data.weekTotalReels / 7);
  const projectedMonthHrs = ((data.weekTotalReels * 24) / 3600) * (30 / 7);

  return (
    <ScrollView contentContainerStyle={styles.scrollContent} showsVerticalScrollIndicator={false}>
      <Text style={styles.pageTitle}>Doomscroll Analysis</Text>
      <Text style={styles.pageSub}>7-day patterns, peak hours &amp; binge insights</Text>

      {/* 7-Day Stacked Bar Chart */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>7-Day Reels Trend (Tap a Day)</Text>
        <View style={styles.weekChartRow}>
          {data.week.map((day, idx) => {
            const hPct = (day.total / weekMax) * 100;
            const isSel = idx === selectedDayIdx;
            return (
              <TouchableOpacity
                key={day.date}
                style={styles.barCol}
                onPress={() => setSelectedDayIdx(idx)}
                activeOpacity={0.75}>
                <Text style={[styles.barTopVal, isSel && { color: COLORS.accent }]}>{day.total}</Text>
                <View style={styles.barTrack}>
                  {day.total > 0 && (
                    <View style={[styles.barStack, { height: `${Math.max(6, hPct)}%` }]}>
                      {day.snapchat > 0 && <View style={{ flex: day.snapchat, backgroundColor: COLORS.snap }} />}
                      {day.youtube > 0 && <View style={{ flex: day.youtube, backgroundColor: COLORS.yt }} />}
                      {day.instagram > 0 && <View style={{ flex: day.instagram, backgroundColor: COLORS.ig }} />}
                    </View>
                  )}
                </View>
                <Text style={[styles.barDayLbl, isSel && { color: COLORS.text, fontWeight: '700' }]}>
                  {day.label === 'Today' ? 'Now' : day.label}
                </Text>
              </TouchableOpacity>
            );
          })}
        </View>
        {selectedDay && (
          <View style={styles.dayDetailStrip}>
            <Text style={styles.dayDetailTitle}>{selectedDay.label} ({selectedDay.date})</Text>
            <Text style={styles.dayDetailStats}>
              IG: {selectedDay.instagram} ({formatDuration(selectedDay.igMs)}) · YT: {selectedDay.youtube} ({formatDuration(selectedDay.ytMs)}) · Snap: {selectedDay.snapchat} ({formatDuration(selectedDay.snapMs)})
            </Text>
          </View>
        )}
      </View>

      {/* 24-Hour Heatmap */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Today&apos;s Hourly Heatmap</Text>
        <Text style={styles.cardSub}>
          {data.peakHour >= 0 ? `Peak scrolling hour: ${formatHourLabel(data.peakHour)} (${data.peakHourCount} reels)` : 'No hourly spikes recorded yet today.'}
        </Text>
        <View style={styles.hourGrid}>
          {data.hourlyCombined.map((cnt, h) => {
            const ratio = cnt / hourMax;
            const bg =
              cnt === 0
                ? COLORS.cardAlt
                : ratio > 0.7
                ? COLORS.cooked
                : ratio > 0.4
                ? COLORS.warn
                : COLORS.accent;
            return (
              <View key={h} style={styles.hourCellWrap}>
                <View style={[styles.hourBar, { height: Math.max(8, Math.round(ratio * 42)), backgroundColor: bg }]} />
                {h % 6 === 0 && <Text style={styles.hourLbl}>{h === 0 ? '12a' : h === 12 ? '12p' : h < 12 ? `${h}a` : `${h - 12}p`}</Text>}
              </View>
            );
          })}
        </View>
      </View>

      {/* 7-Day Screen Time Breakdown */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>7-Day Screen Time Totals</Text>
        <Text style={styles.bigInsight}>{formatDuration(weekScreenTotal)} total</Text>
        <Text style={styles.cardSub}>
          IG {formatDuration(weekScreenIg)} · YT {formatDuration(weekScreenYt)} · Snap {formatDuration(weekScreenSnap)}
        </Text>
      </View>

      {/* Behavioral Insights */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Reality-Check Insights</Text>
        <View style={styles.insightRow}>
          <Text style={styles.insightKey}>Daily Average (7d)</Text>
          <Text style={styles.insightVal}>{avgDailyReels} reels / day</Text>
        </View>
        <View style={styles.insightRow}>
          <Text style={styles.insightKey}>7-Day Platform Leader</Text>
          <Text style={styles.insightVal}>
            {data.weekTotalReels === 0
              ? '—'
              : data.weekInstagram >= data.weekYoutube && data.weekInstagram >= data.weekSnapchat
              ? `Instagram (${data.weekInstagram})`
              : data.weekYoutube >= data.weekSnapchat
              ? `YouTube (${data.weekYoutube})`
              : `Snapchat (${data.weekSnapchat})`}
          </Text>
        </View>
        <View style={styles.insightRow}>
          <Text style={styles.insightKey}>Est. Short-Video Pace</Text>
          <Text style={[styles.insightVal, { color: projectedMonthHrs > 20 ? COLORS.cooked : COLORS.accent }]}>
            ~{projectedMonthHrs.toFixed(1)} hrs / month
          </Text>
        </View>
      </View>
    </ScrollView>
  );
}

/* ─────────────────────────── LIMITS TAB ─────────────────────────── */
export function LimitsTab({
  settings,
  perms,
  onSaveSettings,
  onOpenOverlay,
  onOpenNotifications,
  onTestSwipe,
  onResetToday,
}: {
  settings: TrackerSettings;
  perms: PermissionStatus;
  onSaveSettings: (next: TrackerSettings) => void;
  onOpenOverlay: () => void;
  onOpenNotifications: () => void;
  onTestSwipe: (plat: 'instagram' | 'youtube' | 'snapchat') => void;
  onResetToday: () => void;
}) {
  const stepField = (key: keyof TrackerSettings, delta: number, min: number, max: number) => {
    const val = Math.max(min, Math.min(max, (settings[key] as number) + delta));
    onSaveSettings({ ...settings, [key]: val });
  };

  return (
    <ScrollView contentContainerStyle={styles.scrollContent} showsVerticalScrollIndicator={false}>
      <Text style={styles.pageTitle}>Limits &amp; Alerts</Text>
      <Text style={styles.pageSub}>Set daily reel budgets &amp; live floating counter pill</Text>

      <View style={styles.card}>
        <LimitStepper label="Total Daily Reels Limit" value={settings.dailyLimitTotal} accent={COLORS.accent} onMinus={() => stepField('dailyLimitTotal', -5, 5, 500)} onPlus={() => stepField('dailyLimitTotal', 5, 5, 500)} />
        <View style={styles.divider} />
        <LimitStepper label="Instagram Reels" value={settings.limitInstagram} accent={COLORS.ig} onMinus={() => stepField('limitInstagram', -5, 5, 300)} onPlus={() => stepField('limitInstagram', 5, 5, 300)} />
        <LimitStepper label="YouTube Shorts" value={settings.limitYoutube} accent={COLORS.yt} onMinus={() => stepField('limitYoutube', -5, 5, 300)} onPlus={() => stepField('limitYoutube', 5, 5, 300)} />
        <LimitStepper label="Snapchat Spotlight" value={settings.limitSnapchat} accent={COLORS.snap} onMinus={() => stepField('limitSnapchat', -5, 5, 300)} onPlus={() => stepField('limitSnapchat', 5, 5, 300)} />
      </View>

      <View style={styles.card}>
        <ToggleRow
          title="Floating Live Counter Pill"
          subtitle={perms.overlay ? 'Shows tiny bubble inside IG / YT / Snap' : 'Tap to grant Display Over Other Apps permission'}
          value={settings.floatingPillEnabled}
          onChange={v => {
            if (v && !perms.overlay) onOpenOverlay();
            onSaveSettings({ ...settings, floatingPillEnabled: v });
          }}
        />
        <View style={styles.divider} />
        <ToggleRow
          title="Daily Limit Notifications"
          subtitle={perms.notifications ? 'Alerts at 80%, 100%, and every +25 over limit' : 'Tap to enable Android notifications'}
          value={settings.alertsEnabled}
          onChange={v => {
            if (v && !perms.notifications) onOpenNotifications();
            onSaveSettings({ ...settings, alertsEnabled: v });
          }}
        />
        <View style={styles.divider} />
        <ToggleRow
          title="Hinglish Roast Mode"
          subtitle='e.g. "Bhai bas kar! 50 Reels ho gayi"'
          value={settings.roastMode}
          onChange={v => onSaveSettings({ ...settings, roastMode: v })}
        />
      </View>

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Test Counter &amp; Alerts</Text>
        <Text style={styles.cardSub}>Tap to simulate +1 swipe and verify notifications / pill immediately.</Text>
        <View style={styles.testBtnRow}>
          <TouchableOpacity style={[styles.testBtn, { borderColor: COLORS.ig }]} onPress={() => onTestSwipe('instagram')}>
            <Text style={[styles.testBtnText, { color: COLORS.ig }]}>+1 IG</Text>
          </TouchableOpacity>
          <TouchableOpacity style={[styles.testBtn, { borderColor: COLORS.yt }]} onPress={() => onTestSwipe('youtube')}>
            <Text style={[styles.testBtnText, { color: COLORS.yt }]}>+1 YT</Text>
          </TouchableOpacity>
          <TouchableOpacity style={[styles.testBtn, { borderColor: COLORS.snap }]} onPress={() => onTestSwipe('snapchat')}>
            <Text style={[styles.testBtnText, { color: COLORS.snap }]}>+1 Snap</Text>
          </TouchableOpacity>
        </View>
      </View>

      <TouchableOpacity
        style={styles.resetBtn}
        onPress={() =>
          Alert.alert('Reset Today?', "This clears today's reel count back to 0 (7-day history of earlier days stays safe).", [
            { text: 'Cancel', style: 'cancel' },
            { text: 'Reset', style: 'destructive', onPress: onResetToday },
          ])
        }>
        <Text style={styles.resetBtnText}>Reset Today&apos;s Counter</Text>
      </TouchableOpacity>
    </ScrollView>
  );
}

function LimitStepper({
  label,
  value,
  accent,
  onMinus,
  onPlus,
}: {
  label: string;
  value: number;
  accent: string;
  onMinus: () => void;
  onPlus: () => void;
}) {
  return (
    <View style={styles.stepperRow}>
      <View style={styles.platHeaderLeft}>
        <View style={[styles.dot, { backgroundColor: accent }]} />
        <Text style={styles.stepperLabel}>{label}</Text>
      </View>
      <View style={styles.stepperControls}>
        <TouchableOpacity style={styles.stepBtn} onPress={onMinus}>
          <Text style={styles.stepBtnText}>−</Text>
        </TouchableOpacity>
        <Text style={styles.stepVal}>{value}</Text>
        <TouchableOpacity style={styles.stepBtn} onPress={onPlus}>
          <Text style={styles.stepBtnText}>+</Text>
        </TouchableOpacity>
      </View>
    </View>
  );
}

function ToggleRow({
  title,
  subtitle,
  value,
  onChange,
}: {
  title: string;
  subtitle: string;
  value: boolean;
  onChange: (v: boolean) => void;
}) {
  return (
    <View style={styles.toggleRow}>
      <View style={{ flex: 1, paddingRight: 12 }}>
        <Text style={styles.toggleTitle}>{title}</Text>
        <Text style={styles.toggleSub}>{subtitle}</Text>
      </View>
      <Switch
        value={value}
        onValueChange={onChange}
        trackColor={{ false: '#334155', true: COLORS.accent }}
        thumbColor="#FFFFFF"
      />
    </View>
  );
}

/* ─────────────────────────── PRIVACY TAB ─────────────────────────── */
export function PrivacyTab({
  perms,
  onOpenUsage,
  onRequestAccessibility,
  onOpenOverlay,
  onOpenNotifications,
  onOpenBattery,
}: {
  perms: PermissionStatus;
  onOpenUsage: () => void;
  onRequestAccessibility: () => void;
  onOpenOverlay: () => void;
  onOpenNotifications: () => void;
  onOpenBattery: () => void;
}) {
  return (
    <ScrollView contentContainerStyle={styles.scrollContent} showsVerticalScrollIndicator={false}>
      <Text style={styles.pageTitle}>Permissions &amp; Privacy</Text>
      <Text style={styles.pageSub}>100% offline — zero cloud servers, zero spying</Text>

      <View style={styles.card}>
        <PermRow label="Usage Access (Screen Time)" ok={perms.usageAccess} onPress={onOpenUsage} />
        <View style={styles.divider} />
        <PermRow label="Accessibility (Reel Swipes)" ok={perms.accessibility} onPress={onRequestAccessibility} />
        <View style={styles.divider} />
        <PermRow label="Overlay (Floating Pill)" ok={perms.overlay} onPress={onOpenOverlay} optional />
        <View style={styles.divider} />
        <PermRow label="Notifications (Limit Alerts)" ok={perms.notifications} onPress={onOpenNotifications} optional />
      </View>

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Prominent Disclosure</Text>
        <Text style={styles.disclosureText}>
          ThumbPulse uses Android&apos;s AccessibilityService strictly to detect vertical scroll swipes inside Instagram Reels, YouTube Shorts, and Snapchat Spotlight so you can track and limit your doomscrolling.
        </Text>
        <Text style={[styles.disclosureText, { marginTop: 8, color: COLORS.safe }]}>
          ✓ Never reads DMs, chats, comments, captions, or passwords{'\n'}
          ✓ Never records your screen, audio, or camera{'\n'}
          ✓ Zero internet uploads — all counts stay inside your phone
        </Text>
      </View>

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Xiaomi / OPPO / Vivo Tip</Text>
        <Text style={styles.disclosureText}>
          Some phones kill background Accessibility services to save battery. Set ThumbPulse Battery Usage to &quot;Unrestricted / No restrictions&quot; for uninterrupted counting.
        </Text>
        <TouchableOpacity style={[styles.setupChip, { marginTop: 10, alignSelf: 'flex-start' }]} onPress={onOpenBattery}>
          <Text style={styles.setupChipText}>Open App Battery Settings</Text>
        </TouchableOpacity>
      </View>

      <Text style={styles.versionFoot}>ThumbPulse v1.0.0 · Built with React Native &amp; Android Kotlin</Text>
    </ScrollView>
  );
}

function PermRow({
  label,
  ok,
  onPress,
  optional,
}: {
  label: string;
  ok: boolean;
  onPress: () => void;
  optional?: boolean;
}) {
  return (
    <TouchableOpacity style={styles.permRow} onPress={onPress} activeOpacity={0.7}>
      <View style={{ flex: 1 }}>
        <Text style={styles.toggleTitle}>{label}</Text>
        <Text style={styles.toggleSub}>{optional ? 'Optional' : 'Required for tracking'}</Text>
      </View>
      <View style={[styles.permBadge, ok ? styles.permOk : styles.permOff]}>
        <Text style={[styles.permBadgeText, { color: ok ? COLORS.safe : COLORS.warn }]}>
          {ok ? 'ON' : 'Enable ›'}
        </Text>
      </View>
    </TouchableOpacity>
  );
}

const styles = StyleSheet.create({
  scrollContent: { paddingHorizontal: 16, paddingTop: 12, paddingBottom: 110 },
  headerRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 },
  brand: { fontSize: 26, fontWeight: '900', color: COLORS.text, letterSpacing: -0.6 },
  subtitle: { fontSize: 12, color: COLORS.accent, fontWeight: '600', marginTop: 1 },
  refreshBtn: { backgroundColor: COLORS.card, borderWidth: 1, borderColor: COLORS.border, paddingHorizontal: 12, paddingVertical: 8, borderRadius: 12 },
  refreshText: { color: COLORS.text, fontSize: 12.5, fontWeight: '700' },
  setupCard: { backgroundColor: 'rgba(245, 158, 11, 0.1)', borderWidth: 1, borderColor: 'rgba(245, 158, 11, 0.45)', borderRadius: 18, padding: 14, marginBottom: 14 },
  setupTitle: { color: '#FDE68A', fontSize: 15, fontWeight: '800', marginBottom: 4 },
  setupSub: { color: '#CBD5E1', fontSize: 12.5, lineHeight: 18, marginBottom: 10 },
  setupBtns: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  setupChip: { backgroundColor: COLORS.accent, paddingHorizontal: 12, paddingVertical: 8, borderRadius: 10 },
  setupChipDone: { backgroundColor: 'rgba(16, 185, 129, 0.18)', borderWidth: 1, borderColor: COLORS.safe },
  setupChipText: { color: '#090C12', fontSize: 12, fontWeight: '800' },
  setupChipTextDone: { color: COLORS.safe },
  heroCard: { backgroundColor: COLORS.card, borderWidth: 1, borderColor: COLORS.border, borderRadius: 22, padding: 18, marginBottom: 12 },
  heroTop: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  heroLabel: { fontSize: 11, fontWeight: '700', color: COLORS.muted, letterSpacing: 1 },
  statusBadge: { paddingHorizontal: 10, paddingVertical: 4, borderRadius: 999 },
  statusText: { fontSize: 10.5, fontWeight: '900', letterSpacing: 0.6 },
  heroCountRow: { flexDirection: 'row', alignItems: 'baseline', marginTop: 8 },
  heroNumber: { fontSize: 54, fontWeight: '900', color: COLORS.text, letterSpacing: -2 },
  heroGoal: { fontSize: 16, fontWeight: '600', color: COLORS.dim },
  heroNote: { fontSize: 13, color: COLORS.muted, marginBottom: 12 },
  progressTrack: { height: 8, backgroundColor: COLORS.cardAlt, borderRadius: 999, overflow: 'hidden' },
  progressFill: { height: '100%', borderRadius: 999 },
  miniStatsRow: { flexDirection: 'row', gap: 8, marginTop: 14 },
  miniStatBox: { flex: 1, backgroundColor: COLORS.cardAlt, borderRadius: 14, paddingVertical: 10, paddingHorizontal: 8, alignItems: 'center' },
  miniStatVal: { fontSize: 15, fontWeight: '800', color: COLORS.text },
  miniStatLbl: { fontSize: 10.5, color: COLORS.muted, marginTop: 2 },
  card: { backgroundColor: COLORS.card, borderWidth: 1, borderColor: COLORS.border, borderRadius: 18, padding: 15, marginBottom: 12 },
  cardTitle: { fontSize: 14.5, fontWeight: '800', color: COLORS.text, marginBottom: 6 },
  cardSub: { fontSize: 12, color: COLORS.muted, marginBottom: 10 },
  rowBetween: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  linkText: { fontSize: 12.5, color: COLORS.accent, fontWeight: '700' },
  splitBar: { flexDirection: 'row', height: 12, borderRadius: 999, overflow: 'hidden', backgroundColor: COLORS.cardAlt, marginVertical: 10 },
  legendRow: { flexDirection: 'row', justifyContent: 'space-around' },
  legendItem: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  dot: { width: 10, height: 10, borderRadius: 999 },
  legendText: { fontSize: 12, color: COLORS.muted, fontWeight: '600' },
  sectionHeading: { fontSize: 13, fontWeight: '800', color: COLORS.muted, textTransform: 'uppercase', letterSpacing: 0.8, marginVertical: 6 },
  platCard: { backgroundColor: COLORS.card, borderWidth: 1, borderColor: COLORS.border, borderLeftWidth: 4, borderRadius: 16, padding: 14, marginBottom: 10 },
  platHeaderLeft: { flexDirection: 'row', alignItems: 'center', gap: 10, flex: 1 },
  platBadge: { width: 38, height: 38, borderRadius: 12, justifyContent: 'center', alignItems: 'center' },
  platBadgeText: { fontSize: 12.5, fontWeight: '900' },
  platName: { fontSize: 15, fontWeight: '800', color: COLORS.text },
  platSub: { fontSize: 11.5, color: COLORS.muted, marginTop: 1 },
  platCountCol: { alignItems: 'flex-end' },
  platCount: { fontSize: 24, fontWeight: '900', color: COLORS.text },
  platLimit: { fontSize: 10.5, color: COLORS.dim },
  platFooter: { fontSize: 11.5, color: COLORS.muted },
  peakText: { fontSize: 15, fontWeight: '700', color: COLORS.accent },
  pageTitle: { fontSize: 24, fontWeight: '900', color: COLORS.text, letterSpacing: -0.5 },
  pageSub: { fontSize: 12.5, color: COLORS.muted, marginBottom: 14, marginTop: 2 },
  weekChartRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-end', height: 150, marginTop: 10 },
  barCol: { flex: 1, alignItems: 'center' },
  barTopVal: { fontSize: 10.5, color: COLORS.dim, fontWeight: '700', marginBottom: 4 },
  barTrack: { width: 22, height: 104, backgroundColor: COLORS.cardAlt, borderRadius: 8, justifyContent: 'flex-end', overflow: 'hidden' },
  barStack: { width: '100%', borderRadius: 6, overflow: 'hidden' },
  barDayLbl: { fontSize: 10.5, color: COLORS.muted, marginTop: 6 },
  dayDetailStrip: { backgroundColor: COLORS.cardAlt, borderRadius: 12, padding: 10, marginTop: 12 },
  dayDetailTitle: { fontSize: 12.5, fontWeight: '800', color: COLORS.text },
  dayDetailStats: { fontSize: 11.5, color: COLORS.muted, marginTop: 3 },
  hourGrid: { flexDirection: 'row', alignItems: 'flex-end', height: 64, gap: 2, marginTop: 4 },
  hourCellWrap: { flex: 1, alignItems: 'center', justifyContent: 'flex-end' },
  hourBar: { width: '100%', borderRadius: 3 },
  hourLbl: { fontSize: 8.5, color: COLORS.dim, marginTop: 3 },
  bigInsight: { fontSize: 26, fontWeight: '900', color: COLORS.text, marginBottom: 4 },
  insightRow: { flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 8, borderBottomWidth: 0.5, borderBottomColor: COLORS.border },
  insightKey: { fontSize: 13, color: COLORS.muted },
  insightVal: { fontSize: 13, fontWeight: '800', color: COLORS.text },
  divider: { height: 1, backgroundColor: COLORS.border, marginVertical: 10 },
  stepperRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingVertical: 6 },
  stepperLabel: { fontSize: 14, fontWeight: '700', color: COLORS.text },
  stepperControls: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  stepBtn: { width: 32, height: 32, borderRadius: 10, backgroundColor: COLORS.cardAlt, borderWidth: 1, borderColor: COLORS.border, justifyContent: 'center', alignItems: 'center' },
  stepBtnText: { fontSize: 18, fontWeight: '800', color: COLORS.text },
  stepVal: { minWidth: 34, textAlign: 'center', fontSize: 16, fontWeight: '900', color: COLORS.text },
  toggleRow: { flexDirection: 'row', alignItems: 'center', paddingVertical: 4 },
  toggleTitle: { fontSize: 14, fontWeight: '700', color: COLORS.text },
  toggleSub: { fontSize: 11.5, color: COLORS.muted, marginTop: 2 },
  testBtnRow: { flexDirection: 'row', gap: 8 },
  testBtn: { flex: 1, borderWidth: 1.5, borderRadius: 12, paddingVertical: 10, alignItems: 'center', backgroundColor: COLORS.cardAlt },
  testBtnText: { fontSize: 13, fontWeight: '800' },
  resetBtn: { backgroundColor: 'rgba(239, 68, 68, 0.14)', borderWidth: 1, borderColor: 'rgba(239, 68, 68, 0.45)', paddingVertical: 13, borderRadius: 14, alignItems: 'center', marginBottom: 16 },
  resetBtnText: { color: COLORS.cooked, fontWeight: '800', fontSize: 13.5 },
  permRow: { flexDirection: 'row', alignItems: 'center', paddingVertical: 6 },
  permBadge: { paddingHorizontal: 12, paddingVertical: 6, borderRadius: 999 },
  permOk: { backgroundColor: 'rgba(16, 185, 129, 0.18)' },
  permOff: { backgroundColor: 'rgba(245, 158, 11, 0.18)' },
  permBadgeText: { fontSize: 11.5, fontWeight: '800' },
  disclosureText: { fontSize: 12.5, color: COLORS.muted, lineHeight: 19 },
  versionFoot: { textAlign: 'center', fontSize: 11.5, color: COLORS.dim, marginTop: 6, marginBottom: 14 },
});
