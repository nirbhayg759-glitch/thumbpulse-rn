export interface TrackerSettings {
  dailyLimitTotal: number;
  floatingPillEnabled: boolean;
  alertsEnabled: boolean;
}

export interface DayBreakdown {
  date: string;
  label: string;
  instagram: number;
  youtube: number;
  facebook: number;
  snapchat: number;
  total: number;
  screenMs: number;
}

export interface DashboardData {
  totalReels: number;
  instagramReels: number;
  youtubeReels: number;
  facebookReels: number;
  snapchatReels: number;
  instagramScreenMs: number;
  youtubeScreenMs: number;
  facebookScreenMs: number;
  snapchatScreenMs: number;
  totalScreenMs: number;
  longestBinge: number;
  peakHour: number;
  peakHourCount: number;
  week: DayBreakdown[];
  settings: TrackerSettings;
}

export interface PermissionStatus {
  usageAccess: boolean;
  accessibility: boolean;
  overlay: boolean;
  notifications: boolean;
}

export type PlatformKey = 'instagram' | 'youtube' | 'facebook' | 'snapchat';
export type TabKey = 'today' | 'settings';

export const THEME = {
  bg: '#F6F7F9',
  card: '#FFFFFF',
  border: '#EAECF0',
  track: '#EEF0F4',
  ink: '#111827',
  muted: '#6B7280',
  subtle: '#9CA3AF',
  blue: '#2563EB',
  blueSoft: '#EFF6FF',
  green: '#059669',
  greenSoft: '#ECFDF5',
  amber: '#D97706',
  amberSoft: '#FFFBEB',
  red: '#DC2626',
  ig: '#E1306C',
  yt: '#EF4444',
  fb: '#1877F2',
  snap: '#F59E0B',
};

export function formatDuration(ms: number): string {
  if (!ms || ms <= 0) return '0m';
  const totalMin = Math.floor(ms / 60000);
  const h = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  if (h > 0) return `${h}h ${m}m`;
  if (totalMin > 0) return `${totalMin}m`;
  return `${Math.floor(ms / 1000)}s`;
}

export function formatHour(h: number): string {
  if (h < 0 || h > 23) return '—';
  const f = (x: number) => {
    const m = x % 24;
    return `${m % 12 === 0 ? 12 : m % 12} ${m < 12 ? 'AM' : 'PM'}`;
  };
  return `${f(h)}–${f(h + 1)}`;
}
