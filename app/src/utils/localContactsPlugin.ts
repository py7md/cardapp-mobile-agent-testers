import { Capacitor, registerPlugin } from '@capacitor/core';

export interface LocalContactsPlugin {
  getLocalAndSimContacts: () => Promise<{
    contacts: Array<{
      name?: string;
      displayName?: string;
      phone?: string;
      phoneNumber?: string;
      phones?: Array<{ number: string }>;
    }>;
  }>;
  generatePdfReport?: (options: {
    reportType: 'weekly' | 'monthly' | string;
    startDate: string;
    endDate: string;
    distributorName: string;
    networkName: string;
    cardSales: Array<{
      category: number;
      label: string;
      quantity: number;
      total: number;
    }>;
    groceriesPerformance: Array<{
      name: string;
      isPro?: boolean;
      q100: number;
      q200: number;
      q250: number;
      q300: number;
      q500: number;
      total: number;
    }>;
    newGroceries: string[];
    inactiveGroceries: string[];
    financials: {
      totalSales: number;
      totalCollected: number;
      totalDebt: number;
    };
  }) => Promise<{
    success: boolean;
    fileName?: string;
    filePath?: string;
  }>;
  shareText?: (options: {
    text: string;
    title?: string;
  }) => Promise<{ success: boolean }>;
  shareFile?: (options: {
    fileName: string;
    base64Data: string;
    mimeType?: string;
    title?: string;
    text?: string;
  }) => Promise<{ success: boolean }>;
  [key: string]: any;
}

/**
 * Singleton LocalContacts plugin instance with idempotency guard.
 * Prevents "Capacitor plugin 'LocalContacts' already registered" error
 * caused by multiple imports or React component remounts / Fast Refresh.
 */
export const LocalContacts = 
  (Capacitor as any).Plugins?.LocalContacts ||
  registerPlugin<LocalContactsPlugin>('LocalContacts');
