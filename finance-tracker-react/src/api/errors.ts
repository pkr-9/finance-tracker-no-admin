import type { FetchBaseQueryError, FetchBaseQueryMeta } from '@reduxjs/toolkit/query';

export interface ApiError {
  status: number | null;
  code: string;
  message: string;
  requestId?: string;
  retryAt?: number;
  fieldErrors: { field: string; code: string; message: string }[];
  saveStatus: 'not-applicable' | 'rejected' | 'unknown';
}

const messages: Record<string, string> = {
  EXPORT_SCOPE_REVOKED: 'Your access changed after this export was requested. Request a new export of your current areas.',
  EXPORT_IN_PROGRESS: 'Wait for your current export to finish before requesting another.',
  EXPORT_RATE_LIMITED: 'You can request five exports per hour. Try again later.',
  EXPORT_EXPIRED: 'This file has expired. Request a fresh export.',
  EXPORT_NOT_READY: 'The export is not ready. Wait for processing to finish.',
  EXPORT_TOO_LARGE: 'This export exceeded its generation limit. Try a smaller period or contact support for an account archive.',
  IMPORT_ALREADY_UPLOADING: 'Finish or cancel the pending upload before starting another file.',
  IMPORT_ALREADY_COMMITTING: 'Wait for the running import or undo in this area to finish.',
  IMPORT_COUNTS_CHANGED: 'The row counts changed. Reload and review the confirmation again.',
  IMPORT_REVIEW_REQUIRED: 'Review each unresolved row, or explicitly skip it, before importing.',
  IMPORT_PREVIEW_EXPIRED: 'The temporary file and preview expired. Saved results and eligible undo remain available.',
  IMPORT_LINK_MISMATCH: 'Choose a saved transaction with the same date, account direction and amount. Reload it if it changed.',
  IMPORT_UNDO_BLOCKED: 'A selected entry changed or gained a linked record. Check undo eligibility again.',
  INVALID_CSV_MAPPING: 'Choose the columns and date, amount and decimal formats used by this file.',
  INVALID_CSV_STRUCTURE: 'Check quoted fields, separators and line endings, then upload a UTF-8 CSV again.',
  INVALID_CSV_ENCODING: 'Save the file as UTF-8 CSV without binary content.',
  CSV_ROW_LIMIT: 'Choose a file with at most 2,000 data rows.',
  CSV_COLUMN_LIMIT: 'Choose a file with at most 50 columns.',
  CSV_CELL_LIMIT: 'Each CSV cell must be no longer than 2,000 characters.',
  UPLOAD_TOO_LARGE: 'Choose a CSV no larger than 5 MiB.',
  UNSUPPORTED_FILE_TYPE: 'Choose a UTF-8 .csv file.',
  AUTHOR_REQUIRED: 'Only the author or household owner may change this shared entry.',
  INVALID_SPLIT: 'Choose distinct beneficiaries and the values required by your split method.',
  PAYER_TOTAL_MISMATCH: 'All payer amounts must add up to the purchase total.',
  SPLIT_TOTAL_MISMATCH: 'Exact shares must equal the total; percentages must add up to 100.',
  INVALID_PERCENTAGE: 'Use a positive percentage up to 100, with at most two decimal places.',
  DUPLICATE_PAYER: 'List each adult or joint account only once.',
  DUPLICATE_BENEFICIARY: 'List each beneficiary only once.',
  OWN_PAYER_REQUIRED: 'You can link private funding only to your own declared payment.',
  CHOOSE_ONE_PAYMENT: 'Choose either a recorded payment or a new payment.',
  FUNDING_EVENT_MISMATCH: 'Choose an expense for a payment, or income for returned money.',
  FUNDING_EXCEEDS_PAYMENT: 'Your private links cannot exceed your declared payment for this shared entry.',
  FUNDING_LINK_LIMIT: 'This entry already has 20 of your active private funding links.',
  FUNDING_DETACHED: 'This link has been detached. Reload your funding list.',
  REFUND_EXCEEDS_PAYER: 'The refund exceeds the amount still returnable to that payer.',
  REFUND_EXCEEDS_SHARE: 'The reduction exceeds that beneficiary’s remaining share.',
  REFUND_TOTAL_MISMATCH: 'Returned money and consumption reductions must both equal the refund total.',
  REFUND_BEFORE_PURCHASE: 'The refund date must be on or after the purchase date.',

  RECURRING_RULE_LIMIT: 'This area has 100 recurring plans, including stopped plans.',
  RECURRING_BACKFILL_LIMIT: 'Start a new plan within the past 366 days or on a future date.',
  INVALID_SCHEDULE: 'Use a repeat interval from 1 to 12, valid dates and a monthly day from 1 to 31.',
  INVALID_TEMPLATE: 'Choose an active account and matching category, title and positive amount.',
  TEMPLATE_NOT_AVAILABLE: 'This template is unavailable in this finance area.',
  RULE_PAUSED: 'Resume this plan before recording or linking a payment.',
  RULE_STOPPED: 'This plan is permanently stopped. Create another plan to schedule future dates.',
  RULE_STATE_UNCHANGED: 'The plan already has this status. Reload it to review.',
  MISSED_DATES_POLICY_REQUIRED: 'Choose whether to keep or skip dates missed while paused.',
  OCCURRENCE_EVENT_MISMATCH: 'Choose a payment with the same direction and category as this expected date.',
  OCCURRENCE_EVENT_USED: 'This payment is already linked to another expected date.',
  OCCURRENCE_ALREADY_RESOLVED: 'This date already has an outcome. Reset it before making another choice.',
  OCCURRENCE_NOT_RESOLVED: 'There is no saved outcome to reset.',
  BUDGET_EXISTS: 'This category already has a budget for that month. Edit the saved budget instead.',
  EXPENSE_CATEGORY_REQUIRED: 'Choose an expense category for this budget.',
  INVALID_THRESHOLD: 'Use a whole alert percentage from 1 to 100.',
  INVALID_MONTH: 'Choose a valid month using YYYY-MM.',
  NAME_EXISTS: 'This name is already used in the area, including archived records. Choose another name.',
  ACCOUNT_LIMIT: 'This area has reached its limit of 20 accounts, including archived accounts.',
  CATEGORY_LIMIT: 'This area has reached its limit of 200 categories, including archived categories.',
  DEFAULT_CATEGORY_PROTECTED: 'The Uncategorized defaults must remain available.',
  OPENING_AFTER_ACTIVITY: 'The opening date must be on or before all recorded activity in this account.',
  BEFORE_ACCOUNT_OPENING: 'Correct the opening date before recording earlier activity.',
  INVALID_ACTUAL_DATE: 'Choose today or an earlier date in the selected timezone.',
  AMOUNT_OUT_OF_RANGE: 'Use an amount up to 999999999.99, with at most two decimal places.',
  ACCOUNT_ARCHIVED: 'Restore this account before adding new entries.',
  CATEGORY_ARCHIVED: 'Choose an active category or restore this one.',
  EVENT_LIMIT: 'This area has reached its record limit. Existing records remain available.',

  AREA_EXISTS: 'You already have this private area. Choose it from Your areas.',
  HOUSEHOLD_LIMIT: 'You can belong to at most three households.',
  MEMBER_LIMIT: 'All ten adult places are occupied or reserved by pending invitations.',
  DEPENDENT_LIMIT: 'This household already has ten active dependent aliases.',
  INVITATION_EXISTS: 'A pending invitation already exists for this email.',
  INVITATION_INVALID: 'This invitation is unavailable, expired, or intended for another verified email.',
  INVITATION_FINAL: 'This invitation is no longer pending. Refresh the invitation list.',
  ALREADY_MEMBER: 'This adult already belongs to the household.',
  OWNER_REQUIRED: 'Only the current area owner can do this.',
  INVALID_NEW_OWNER: 'Choose another active adult member as the new owner.',
  INVALID_RESPONSIBLE_ADULT: 'Choose an active adult from this household.',
  PARTICIPANT_INACTIVE: 'This participant is archived. Refresh the member list.',
  WORKSPACE_READ_ONLY: 'This area is read-only.',
  INVALID_CREDENTIALS: 'The sign-in details are incorrect. Check them and try again.',
  PASSWORD_POLICY: 'Use 15–128 characters and avoid common passwords. Spaces and password-manager paste are welcome.',
  TOKEN_INVALID: 'This link is invalid or expired. Request a new link.',
  POLICY_ACCEPTANCE_REQUIRED: 'Review the current terms and privacy notice and confirm that you are at least 18.',
  REGISTRATION_CLOSED: 'Registration is currently closed. Please try again later.',
  REAUTHENTICATION_REQUIRED: 'Confirm your current password before changing account security.',
  EMAIL_VERIFICATION_REQUIRED: 'Verify your email before using financial features.',
  INVALID_TIMEZONE: 'Choose a valid timezone, such as Asia/Kolkata.',
  AUTHENTICATION_REQUIRED: 'Please sign in to continue.',
  SESSION_EXPIRED: 'Your session ended. Unsaved changes were cleared.',
  SESSION_CHANGED: 'Your session changed. Open the page again before continuing.',
  STALE_VERSION: 'This record changed. Refresh it and review your changes before saving again.',
  PRECONDITION_REQUIRED: 'Refresh the record before making changes.',
  IDEMPOTENCY_KEY_REUSED: 'This command was already used for a different action. Review your changes.',
  CSRF_INVALID: 'Your security token changed. Please try again.',
  INVALID_AMOUNT: 'Enter an amount with at most two decimal places.',
  SUM_MISMATCH: 'The amounts must add up to the total.',
};
const statuses: Record<number, string> = {
  400: 'Check the request fields and try again.', 401: messages.AUTHENTICATION_REQUIRED,
  403: 'You do not have access to this action.', 404: 'This item is unavailable.',
  409: 'This action conflicts with an existing record. Review it before continuing.',
  410: 'This item is no longer available.', 412: messages.STALE_VERSION,
  413: 'This request is too large.', 422: 'Some entries need attention.',
  428: messages.PRECONDITION_REQUIRED, 429: 'Too many requests. Please wait before trying again.',
};
export const isUuid = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(value);
export const record = (value: unknown): Record<string, unknown> => value && typeof value === 'object' && !Array.isArray(value) ? value as Record<string, unknown> : {};
const safeCode = (value: unknown) => typeof value === 'string' && /^[A-Z][A-Z0-9_]{0,63}$/.test(value) ? value : undefined;

export function clientError(code: string, message: string): ApiError {
  return { status: null, code, message, fieldErrors: [], saveStatus: 'rejected' };
}

export function normalizeError(error: FetchBaseQueryError, meta?: FetchBaseQueryMeta, write = false): ApiError {
  const status = typeof error.status === 'number' ? error.status : error.status === 'PARSING_ERROR' ? error.originalStatus : null;
  const body = 'data' in error ? record(error.data) : {};
  const code = safeCode(body.code) ?? (status ? `HTTP_${status}` : String(error.status));
  const headerId = meta?.response?.headers.get('X-Request-ID');
  const requestId = isUuid(headerId) ? headerId : isUuid(body.requestId) ? body.requestId : undefined;
  const unknown = write && (status === null || status >= 500 || (error.status === 'PARSING_ERROR' && status >= 200 && status < 300));
  const rawRetry = meta?.response?.headers.get('Retry-After');
  const seconds = rawRetry && /^\d+$/.test(rawRetry) ? Number(rawRetry) : rawRetry ? Math.ceil((Date.parse(rawRetry) - Date.now()) / 1000) : 0;
  const fieldErrors = Array.isArray(body.errors) ? body.errors.slice(0, 100).flatMap(item => {
    const field = record(item);
    if (typeof field.field !== 'string' || field.field.length > 128 || !/^[A-Za-z]\w*(?:(?:\.\w+)|(?:\[\d+\]))*$/.test(field.field)) return [];
    const code = safeCode(field.code) ?? 'INVALID_VALUE';
    return [{ field: field.field, code, message: messages[code] ?? 'Review this value.' }];
  }) : [];
  return {
    status, code, requestId, fieldErrors,
    retryAt: seconds > 0 && Number.isFinite(seconds) ? Date.now() + Math.min(seconds, 3600) * 1000 : undefined,
    message: unknown ? 'Save status is unknown. Check the result or retry the same action.' : messages[code] ?? (status ? statuses[status] : undefined) ??
      (error.status === 'PARSING_ERROR' ? 'The service returned an unreadable response.' : 'The service is unavailable. Please try again.'),
    saveStatus: write ? unknown ? 'unknown' : 'rejected' : 'not-applicable',
  };
}

export function formErrors(error: ApiError, allowedFields: readonly string[], setError: (field: string, message: string) => void) {
  for (const field of error.fieldErrors) if (allowedFields.includes(field.field)) setError(field.field, field.message);
}
