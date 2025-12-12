export type CohortStatus = 'PENDING' | 'DEPLOYING' | 'RUNNING' | 'PAUSED' | 'FAILED' | 'DELETED';

export type WindowType = 'tumbling' | 'sliding' | 'session';
export type TimeUnit = 'seconds' | 'minutes' | 'hours' | 'days';
export type FilterOp = '=' | '!=' | '>' | '>=' | '<' | '<=' | 'in' | 'not_in' | 'is_null' | 'is_not_null';
export type AggregateFunc = 'count' | 'sum' | 'avg' | 'min' | 'max';
export type CompareOp = '>=' | '>' | '=' | '<' | '<=';
export type MatchType = 'all' | 'any';

export interface Window {
  type: WindowType;
  size: number;
  unit: TimeUnit;
  slide?: number;
}

export interface Filter {
  field: string;
  op: FilterOp;
  value: string | number | boolean | string[];
}

export interface Condition {
  fn: AggregateFunc;
  field?: string;
  op: CompareOp;
  value: number;
}

export interface EventGroup {
  event: string;
  filter?: Filter[];
  having: Condition[];
  match?: MatchType;
}

export interface Rule {
  window: Window;
  groups: EventGroup[];
  match?: MatchType;
}

export interface CohortDefinition {
  name: string;
  description?: string;
  rule: Rule;
  ttlSeconds?: number;
}

export interface Cohort {
  id: string;
  name: string;
  description?: string;
  rule: Rule;
  ttlSeconds?: number;
  status: CohortStatus;
  createdAt: string;
  createdBy: string;
  errorMessage?: string;
}

export interface CohortMembership {
  cohortId: string;
  cohortName?: string;
  expiresAt?: number | null;
}

export interface MembershipCheckResult {
  userId: string;
  cohorts: string[];
  memberships?: CohortMembership[];
}

export interface CohortMember {
  userId: string;
  expiresAt?: number | null;
}

export const STATUS_CONFIG: Record<CohortStatus, { label: string; color: string; bgColor: string }> = {
  PENDING: { label: 'Pending', color: 'text-carbon-400', bgColor: 'bg-carbon-700' },
  DEPLOYING: { label: 'Deploying', color: 'text-amber-400', bgColor: 'bg-amber-500/20' },
  RUNNING: { label: 'Running', color: 'text-mint-400', bgColor: 'bg-mint-500/20' },
  PAUSED: { label: 'Paused', color: 'text-electric-400', bgColor: 'bg-electric-500/20' },
  FAILED: { label: 'Failed', color: 'text-coral-400', bgColor: 'bg-coral-500/20' },
  DELETED: { label: 'Deleted', color: 'text-carbon-500', bgColor: 'bg-carbon-800' },
};

