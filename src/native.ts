import { NativeModules, Platform } from 'react-native';
import { DashboardData, PermissionStatus, TrackerSettings } from './types';

const { DoomTrackerModule } = NativeModules;

export const DEFAULT_SETTINGS: TrackerSettings = {
  dailyLimitTotal: 60,
  limitInstagram: 30,
  limitYoutube: 20,
  limitSnapchat: 15,
  floatingPillEnabled: true,
  alertsEnabled: true,
  roastMode: true,
};

export const EMPTY_DASHBOARD: DashboardData = {
  todayKey: '',
  totalReels: 0,
  instagramReels: 0,
  youtubeReels: 0,
  snapchatReels: 0,
  instagramScreenMs: 0,
  youtubeScreenMs: 0,
  snapchatScreenMs: 0,
  totalScreenMs: 0,
  instagramOpens: 0,
  youtubeOpens: 0,
  snapchatOpens: 0,
  longestBinge: 0,
  currentStreak: 0,
  peakHour: -1,
  peakHourCount: 0,
  thumbMeters: 0,
  estReelsMinutes: 0,
  hourlyCombined: Array(24).fill(0),
  hourlyInstagram: Array(24).fill(0),
  hourlyYoutube: Array(24).fill(0),
  hourlySnapchat: Array(24).fill(0),
  weekTotalReels: 0,
  weekInstagram: 0,
  weekYoutube: 0,
  weekSnapchat: 0,
  week: [],
  settings: DEFAULT_SETTINGS,
};

export const TrackerNative = {
  async getPermissionStatus(): Promise<PermissionStatus> {
    if (Platform.OS !== 'android' || !DoomTrackerModule) {
      return { usageAccess: false, accessibility: false, overlay: false, notifications: false };
    }
    return DoomTrackerModule.getPermissionStatus();
  },

  async getDashboardData(): Promise<DashboardData> {
    if (Platform.OS !== 'android' || !DoomTrackerModule) {
      return EMPTY_DASHBOARD;
    }
    const raw: string = await DoomTrackerModule.getDashboardData();
    return JSON.parse(raw) as DashboardData;
  },

  async saveSettings(settings: TrackerSettings): Promise<void> {
    if (Platform.OS !== 'android' || !DoomTrackerModule) return;
    await DoomTrackerModule.saveSettings(JSON.stringify(settings));
  },

  async openUsageAccessSettings(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openUsageAccessSettings();
  },

  async openAccessibilitySettings(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openAccessibilitySettings();
  },

  async openOverlaySettings(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openOverlaySettings();
  },

  async openNotificationSettings(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openNotificationSettings();
  },

  async openAppBatterySettings(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openAppBatterySettings();
  },

  async recordTestSwipe(platform: 'instagram' | 'youtube' | 'snapchat'): Promise<number> {
    if (!DoomTrackerModule) return 0;
    return DoomTrackerModule.recordTestSwipe(platform);
  },

  async resetToday(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.resetToday();
  },
};
