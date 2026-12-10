import { ShopZone } from '../types';

// Local persistence and activation utility (Firebase SDK completely removed)

// Default app serial used when restoring local backups without a stored serial
export const DEFAULT_APP_SERIAL = 'DAH-NETWORK-APP';
export const VALID_SERIALS: string[] = [DEFAULT_APP_SERIAL];

/**
 * Validates serial format for backward-compatible local backups
 */
export function verifySerialFormat(serial: string): boolean {
  if (!serial || typeof serial !== 'string') return false;
  const normalized = serial.trim().toUpperCase();
  if (normalized === DEFAULT_APP_SERIAL) return true;
  return /^DAH-[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(normalized);
}

/**
 * Handles activation locally and restores any existing local state
 */
export async function activateAndRecover({
  serial,
  networkName
}: {
  serial: string;
  networkName: string;
}): Promise<{
  success: boolean;
  message: string;
  isNewActivation: boolean;
  restoredData?: {
    salesHistory: any[];
    shops: any[];
    agents?: any[];
    zones?: ShopZone[];
    wholesaleBonuses?: any[];
    prices?: any;
    distributorName?: string;
    distributorPhone?: string;
    pdfFooterNote?: string;
    isSoundEnabled?: boolean;
    customMessageTemplates?: Record<string, string>;
    theme?: string;
    customLogoUrl?: string | null;
    balanceLimit?: number;
    isPurchasesEnabled?: boolean;
    isThermalMode?: boolean;
    autoShareChannel?: string;
    isAutoDownloadEnabled?: boolean;
  };
}> {
  const trimmedSerial = serial.trim().toUpperCase();
  const trimmedNetwork = networkName.trim();

  if (!verifySerialFormat(trimmedSerial)) {
    return {
      success: false,
      message: 'سيريال التفعيل غير صحيح أو غير مدرج في نظام الأكواد المعتمدة لدينا!',
      isNewActivation: false
    };
  }

  // Save activation details locally
  localStorage.setItem('is_activated', 'true');
  localStorage.setItem('activated_serial', trimmedSerial);
  localStorage.setItem('network_name', trimmedNetwork);

  // Check if local backup exists
  const savedBackup = localStorage.getItem('local_app_backup');
  if (savedBackup) {
    try {
      const backupData = JSON.parse(savedBackup);
      return {
        success: true,
        message: `تم التفعيل بنجاح واستعادة البيانات المخزنة محلياً لشبكة (${trimmedNetwork})! 🎉`,
        isNewActivation: false,
        restoredData: {
          salesHistory: Array.isArray(backupData.salesHistory) ? backupData.salesHistory : [],
          shops: Array.isArray(backupData.shops) ? backupData.shops : [],
          agents: Array.isArray(backupData.agents) ? backupData.agents : undefined,
          zones: Array.isArray(backupData.zones) ? backupData.zones : undefined,
          wholesaleBonuses: Array.isArray(backupData.wholesaleBonuses) ? backupData.wholesaleBonuses : undefined,
          prices: backupData.prices || null,
          distributorName: backupData.distributorName || '',
          distributorPhone: backupData.distributorPhone || '',
          pdfFooterNote: backupData.pdfFooterNote || '',
          isSoundEnabled: backupData.isSoundEnabled ?? true,
          customMessageTemplates: backupData.customMessageTemplates && typeof backupData.customMessageTemplates === 'object' ? backupData.customMessageTemplates : undefined,
          theme: typeof backupData.theme === 'string' ? backupData.theme : undefined,
          customLogoUrl: backupData.customLogoUrl === null || typeof backupData.customLogoUrl === 'string' ? backupData.customLogoUrl : undefined,
          balanceLimit: typeof backupData.balanceLimit === 'number' ? backupData.balanceLimit : undefined,
          isPurchasesEnabled: typeof backupData.isPurchasesEnabled === 'boolean' ? backupData.isPurchasesEnabled : undefined,
          isThermalMode: typeof backupData.isThermalMode === 'boolean' ? backupData.isThermalMode : undefined,
          autoShareChannel: typeof backupData.autoShareChannel === 'string' ? backupData.autoShareChannel : undefined,
          isAutoDownloadEnabled: typeof backupData.isAutoDownloadEnabled === 'boolean' ? backupData.isAutoDownloadEnabled : undefined
        }
      };
    } catch (e) {
      console.error('Failed parsing local backup:', e);
    }
  }

  return {
    success: true,
    message: `تم التفعيل المحلي وربط شبكة (${trimmedNetwork}) بنجاح! 🚀`,
    isNewActivation: true
  };
}

/**
 * Saves current app state to local storage backup
 */
export async function pushLocalBackup({
  serial,
  networkName,
  salesHistory,
  shops,
  agents,
  zones,
  wholesaleBonuses,
  prices,
  isSoundEnabled,
  distributorName,
  distributorPhone,
  pdfFooterNote,
  customMessageTemplates,
  theme,
  customLogoUrl,
  balanceLimit,
  isPurchasesEnabled,
  isThermalMode,
  autoShareChannel,
  isAutoDownloadEnabled
}: {
  serial: string;
  networkName: string;
  salesHistory: any[];
  shops: any[];
  agents?: any[];
  zones?: ShopZone[];
  wholesaleBonuses?: any[];
  prices: any;
  isSoundEnabled: boolean;
  distributorName: string;
  distributorPhone: string;
  pdfFooterNote: string;
  customMessageTemplates?: Record<string, string>;
  theme?: string;
  customLogoUrl?: string | null;
  balanceLimit?: number;
  isPurchasesEnabled?: boolean;
  isThermalMode?: boolean;
  autoShareChannel?: string;
  isAutoDownloadEnabled?: boolean;
}): Promise<boolean> {
  try {
    const resolvedBonusRecords = wholesaleBonuses ?? (() => {
      try {
        const raw = localStorage.getItem('wholesale_bonus_records');
        return raw ? JSON.parse(raw) : [];
      } catch {
        return [];
      }
    })();

    const resolvedTemplates = customMessageTemplates ?? (() => {
      try {
        const raw = localStorage.getItem('custom_message_templates');
        return raw ? JSON.parse(raw) : {};
      } catch {
        return {};
      }
    })();

    const backupPayload = {
      serial,
      networkName,
      salesHistory,
      shops,
      agents: agents ?? [],
      zones: zones ?? [],
      wholesaleBonuses: resolvedBonusRecords,
      prices,
      isSoundEnabled,
      distributorName,
      distributorPhone,
      pdfFooterNote,
      customMessageTemplates: resolvedTemplates,
      theme,
      customLogoUrl: customLogoUrl ?? null,
      balanceLimit,
      isPurchasesEnabled,
      isThermalMode,
      autoShareChannel,
      isAutoDownloadEnabled,
      updatedAt: new Date().toISOString()
    };
    localStorage.setItem('local_app_backup', JSON.stringify(backupPayload));
    return true;
  } catch (err) {
    console.error('Failed saving local backup:', err);
    return false;
  }
}
