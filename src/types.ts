export interface TrackerSettings {
  dailyLimitTotal: number;
  limitInstagram: number;
  limitYoutube: number;
  limitSnapchat: number;
  floatingPillEnabled: boolean;
  alertsEnabled: boolean;
  roastMode: boolean;
}

export interface DayBreakdown {
  date: string;
  label: string;
  instagram: number;
  youtube: number;
  snapchat: number;
  total: number;
  longestBinge: number;
  igMs: number;
  ytMs: number;
  snapMs: number;
}

export interface DashboardData {
  todayKey: string;
  totalReels: number;
  instagramReels: number;
  youtubeReels: number;
  snapchatReels: number;
  instagramScreenMs: number;
  youtubeScreenMs: number;
  snapchatScreenMs: number;
  totalScreenMs: number;
  instagramOpens: number;
  youtubeOpens: number;
  snapchatOpens: number;
  longestBinge: number;
  currentStreak: number;
  peakHour: number;
  peakHourCount: number;
  thumbMeters: number;
  estReelsMinutes: number;
  hourlyCombined: number[];
  hourlyInstagram: number[];
  hourlyYoutube: number[];
  hourlySnapchat: number[];
  weekTotalReels: number;
  weekInstagram: number;
  weekYoutube: number;
  weekSnapchat: number;
  week: DayBreakdown[];
  settings: TrackerSettings;
}

export interface PermissionStatus {
  usageAccess: boolean;
  accessibility: boolean;
  overlay: boolean;
  notifications: boolean;
}

export type TabKey = 'pulse' | 'analysis' | 'limits' | 'privacy';

export const COLORS = {
  bg: '#090C12',
  card: '#121722',
  cardAlt: '#182030',
  border: '#232D42',
  text: '#F8FAFC',
  muted: '#94A3B8',
  dim: '#64748B',
  accent: '#2DD4BF',
  accentSoft: 'rgba(45, 212, 191, 0.14)',
  ig: '#E1306C',
  igSoft: 'rgba(225, 48, 108, 0.16)',
  yt: '#FF3B30',
  ytSoft: 'rgba(255, 59, 48, 0.16)',
  snap: '#FFFC00',
  snapSoft: 'rgba(255, 252, 0, 0.16)',
  safe: '#10B981',
  warn: '#F59E0B',
  cooked: '#EF4444',
};

export function formatDuration(ms: number): string {
  if (!ms || ms <= 0) return '0m';
  const totalMin = Math.floor(ms / 60000);
  const h = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  if (h > 0) return `${h}h ${m}m`;
  if (totalMin > 0) return `${totalMin}m`;
  const s = Math.floor(ms / 1000);
  return `${s}s`;
}

export function formatThumbDistance(meters: number): string {
  if (!meters || meters <= 0) return '0 m';
  if (meters >= 1000) return `${(meters / 1000).toFixed(2)} km`;
  return `${meters.toFixed(1)} m`;
}

export function formatHourLabel(hour: number): string {
  if (hour < 0 || hour > 23) return 'No data yet';
  const fmt = (h: number) => {
    const mod = h % 24;
    const suffix = mod < 12 ? 'AM' : 'PM';
    const hr12 = mod % 12 === 0 ? 12 : mod % 12;
    return `${hr12} ${suffix}`;
  };
  return `${fmt(hour)} – ${fmt(hour + 1)}`;
}

export function getStatusMeta(total: number, limit: number): {
  label: string;
  color: string;
  bg: string;
  note: string;
} {
  const ratio = limit > 0 ? total / limit : 0;
  if (total === 0) {
    return {
      label: 'LOCKED IN',
      color: COLORS.safe,
      bg: 'rgba(16, 185, 129, 0.15)',
      note: 'Zero reels today. Brain battery at 100%!',
    };
  }
  if (ratio < 0.5) {
    return {
      label: 'CLEAN',
      color: COLORS.safe,
      bg: 'rgba(16, 185, 129, 0.15)',
      note: 'Under control. Keep scrolling intentional.',
    };
  }
  if (ratio < 0.85) {
    return {
      label: 'WARMING UP',
      color: COLORS.warn,
      bg: 'rgba(245, 158, 11, 0.16)',
      note: 'Getting close to your daily goal.',
    };
  }
  if (ratio <= 1.15) {
    return {
      label: 'DOOMSCROLLING',
      color: '#FB923C',
      bg: 'rgba(251, 146, 60, 0.18)',
      note: 'Limit hit zone! Time to put the phone down.',
    };
  }
  return {
    label: 'COOKED',
    color: COLORS.cooked,
    bg: 'rgba(239, 68, 68, 0.18)',
    note: 'Heavy binge detected. Lock in & take a break!',
  };
}
