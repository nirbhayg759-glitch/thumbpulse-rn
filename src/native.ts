import { NativeModules, PermissionsAndroid, Platform } from 'react-native';
import { DashboardData, PermissionStatus, PlatformKey, TrackerSettings } from './types';

const { DoomTrackerModule } = NativeModules;

export const DEFAULT_SETTINGS: TrackerSettings = {
  dailyLimitTotal: 60,
  floatingPillEnabled: true,
  alertsEnabled: true,
};

export const EMPTY_DASHBOARD: DashboardData = {
  totalReels: 0,
  instagramReels: 0,
  youtubeReels: 0,
  facebookReels: 0,
  snapchatReels: 0,
  instagramScreenMs: 0,
  youtubeScreenMs: 0,
  facebookScreenMs: 0,
  snapchatScreenMs: 0,
  totalScreenMs: 0,
  longestBinge: 0,
  peakHour: -1,
  peakHourCount: 0,
  week: [],
  settings: DEFAULT_SETTINGS,
};

export const DoomNative = {
  async getPermissions(): Promise<PermissionStatus> {
    if (Platform.OS !== 'android' || !DoomTrackerModule) {
      return { usageAccess: false, accessibility: false, overlay: false, notifications: false };
    }
    return DoomTrackerModule.getPermissionStatus();
  },

  async getDashboard(): Promise<DashboardData> {
    if (Platform.OS !== 'android' || !DoomTrackerModule) return EMPTY_DASHBOARD;
    const raw: string = await DoomTrackerModule.getDashboardData();
    return JSON.parse(raw) as DashboardData;
  },

  async saveSettings(settings: TrackerSettings): Promise<void> {
    if (Platform.OS === 'android' && DoomTrackerModule) {
      await DoomTrackerModule.saveSettings(JSON.stringify(settings));
    }
  },

  async requestNotificationsPopup(): Promise<boolean> {
    if (Platform.OS === 'android' && Number(Platform.Version) >= 33) {
      try {
        const res = await PermissionsAndroid.request(
          PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS,
        );
        return res === PermissionsAndroid.RESULTS.GRANTED;
      } catch {
        return false;
      }
    }
    if (DoomTrackerModule) await DoomTrackerModule.openNotificationSettings();
    return true;
  },

  async openUsage(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openUsageAccessSettings();
  },

  async openAccessibility(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openAccessibilitySettings();
  },

  async openOverlay(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openOverlaySettings();
  },

  async openBattery(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.openAppBatterySettings();
  },

  async testSwipe(platform: PlatformKey): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.recordTestSwipe(platform);
  },

  async resetToday(): Promise<void> {
    if (DoomTrackerModule) await DoomTrackerModule.resetToday();
  },
};
