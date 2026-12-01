import { UserRole } from '../core/token-storage';

export type LoginStep = 'PASSWORD_CHANGE' | 'MFA_SETUP' | 'MFA_VERIFY' | 'DONE';

export interface LoginStepResponse {
  step: LoginStep;
  token?: string;
  accessToken?: string;
  role?: UserRole;
  merchantId?: string;
  expiresIn?: number;
}

export interface MfaSetupResponse {
  otpauthUri: string;
  qrCodeDataUri: string;
  secretForManualEntry: string;
}

export interface Me {
  username: string;
  email: string;
  role: UserRole;
  merchantId?: string;
  merchantCode?: string;
  merchantName?: string;
  /** app.security.idle-timeout-minutes from the backend. */
  idleTimeoutMinutes: number;
}

export interface RefreshResponse {
  accessToken: string;
  expiresIn: number;
}

export type MerchantStatus = 'ACTIVE' | 'SUSPENDED';

export interface MerchantSummary {
  id: string;
  merchantCode: string;
  name: string;
  status: MerchantStatus;
  adminUsername: string | null;
  activeMethodsCount: number;
  createdAt: string;
}

export interface CreateMerchantResponse {
  merchantId: string;
  merchantCode: string;
  apiKey: string;
  sharedSecret: string;
  adminUsername: string;
  temporaryPassword: string;
}

export interface ResetPasswordResponse {
  merchantId: string;
  adminUsername: string;
  temporaryPassword: string;
}

export interface PaymentMethodView {
  code: string;
  name: string;
  pluginType: 'INTERNAL' | 'REMOTE';
  baseUrl: string | null;
  active: boolean;
  health: 'UP' | 'DOWN' | null;
}

export interface AuditLogEntry {
  id: string;
  createdAt: string;
  actor: string | null;
  action: string;
  entityType: string | null;
  entityId: string | null;
  outcome: 'SUCCESS' | 'FAILURE';
  correlationId: string | null;
  details: string | null;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface MerchantSettings {
  merchantCode: string;
  name: string;
  successUrl: string | null;
  failedUrl: string | null;
  errorUrl: string | null;
  webhookUrl: string | null;
}

export interface MerchantPaymentMethod {
  code: string;
  name: string;
  pluginType: 'INTERNAL' | 'REMOTE';
  active: boolean;
  configured: boolean;
  maskedConfig: Record<string, unknown> | null;
  /** From the backend configuration; an empty list means any JSON object. */
  requiredConfigFields: string[];
}

export interface Credentials {
  merchantCode: string;
  apiKey: string;
  sharedSecret: string;
}

export type TransactionStatus =
  | 'CREATED'
  | 'PENDING'
  | 'SUCCESS'
  | 'FAILED'
  | 'ERROR'
  | 'EXPIRED'
  | 'REFUNDED';

export const TRANSACTION_STATUSES: TransactionStatus[] = [
  'CREATED',
  'PENDING',
  'SUCCESS',
  'FAILED',
  'ERROR',
  'EXPIRED',
  'REFUNDED',
];

export interface Transaction {
  merchantOrderId: string;
  pspTransactionId: string;
  amount: number;
  currency: string;
  status: TransactionStatus;
  paymentMethodCode: string | null;
  createdAt: string;
  updatedAt: string;
}
