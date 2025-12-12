import type { Cohort, CohortDefinition, MembershipCheckResult, CohortMember } from '../types/cohort';

const API_BASE = '/api/v1';

class ApiError extends Error {
  constructor(public status: number, message: string, public details?: unknown) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      'X-User-Id': 'admin-ui',
      ...options.headers,
    },
  });

  if (!response.ok) {
    let details;
    let errorMessage = `Request failed: ${response.statusText}`;
    try {
      const errorData = await response.json();
      details = errorData;
      // Extract better error message from response
      if (errorData.message) {
        errorMessage = errorData.message;
      } else if (errorData.error) {
        errorMessage = errorData.error;
      }
    } catch {
      // If response is not JSON, try to get text
      try {
        const text = await response.text();
        if (text) errorMessage = text.substring(0, 200);
      } catch {
        // ignore
      }
    }
    throw new ApiError(response.status, errorMessage, details);
  }

  if (response.status === 204 || response.headers.get('content-length') === '0') {
    return undefined as T;
  }

  return response.json();
}

export const cohortApi = {
  list: () => request<Cohort[]>('/cohorts'),
  
  get: (id: string) => request<Cohort>(`/cohorts/${id}`),
  
  create: (definition: CohortDefinition) => 
    request<Cohort>('/cohorts', {
      method: 'POST',
      body: JSON.stringify(definition),
    }),
  
  pause: (id: string) => 
    request<void>(`/cohorts/${id}/pause`, { method: 'POST' }),
  
  resume: (id: string) => 
    request<void>(`/cohorts/${id}/resume`, { method: 'POST' }),
  
  delete: (id: string) => 
    request<void>(`/cohorts/${id}`, { method: 'DELETE' }),
};

export const membershipApi = {
  check: async (userId: string): Promise<MembershipCheckResult> => {
    const response = await request<{ userId: string; cohorts: Array<{ cohortId: string; expiresAt?: number | null }> }>(`/users/${userId}/cohorts`);
    return {
      userId: response.userId,
      cohorts: response.cohorts.map(c => c.cohortId),
      memberships: response.cohorts.map(c => ({ cohortId: c.cohortId, expiresAt: c.expiresAt }))
    };
  },
  
  checkBatch: async (userIds: string[]): Promise<MembershipCheckResult[]> => {
    const response = await request<Record<string, { userId: string; cohorts: Array<{ cohortId: string; expiresAt?: number | null }> }>>('/memberships/batch', {
      method: 'POST',
      body: JSON.stringify({ userIds }),
    });
    // Response is a map keyed by userId, convert to array maintaining order
    return userIds.map(userId => {
      const r = response[userId];
      return {
        userId: r?.userId || userId,
        cohorts: (r?.cohorts || []).map(c => c.cohortId),
        memberships: (r?.cohorts || []).map(c => ({ cohortId: c.cohortId, expiresAt: c.expiresAt }))
      };
    });
  },

  checkMembership: async (userId: string, cohortId: string): Promise<{ userId: string; cohortId: string; isMember: boolean }> => {
    return request<{ userId: string; cohortId: string; isMember: boolean }>(`/users/${userId}/cohorts/${cohortId}`);
  },

  getCohortMembers: async (cohortId: string): Promise<CohortMember[]> => {
    try {
    const response = await request<{ members: Array<{ userId: string; expiresAt?: number | null }> }>(`/cohorts/${cohortId}/members`);
    return response.members || [];
    } catch (error: any) {
      // If endpoint doesn't exist (404) or not implemented (501), return empty array
      if (error?.status === 404 || error?.status === 501) {
        throw new ApiError(error.status, 'Members list endpoint not available');
      }
      throw error;
    }
  },

  batchCheckCohort: async (cohortId: string, userIds: string[]): Promise<Record<string, boolean>> => {
    return request<Record<string, boolean>>(`/cohorts/${cohortId}/members/check`, {
      method: 'POST',
      body: JSON.stringify({ userIds }),
    });
  },
};

export const simulatorApi = {
  getStatus: async (): Promise<{ running: boolean; eventsPerSecond: number; totalPublished: number }> => {
    const response = await fetch('/api/simulator/status');
    if (!response.ok) {
      throw new ApiError(response.status, 'Failed to fetch simulator status');
    }
    return response.json();
  },

  start: async (eventsPerSecond: number): Promise<{ status: string; eventsPerSecond: number }> => {
    const response = await fetch(`/api/simulator/start?eventsPerSecond=${eventsPerSecond}`, {
      method: 'POST',
    });
    if (!response.ok) {
      throw new ApiError(response.status, 'Failed to start simulator');
    }
    return response.json();
  },

  stop: async (): Promise<{ status: string }> => {
    const response = await fetch('/api/simulator/stop', {
      method: 'POST',
    });
    if (!response.ok) {
      throw new ApiError(response.status, 'Failed to stop simulator');
    }
    return response.json();
  },

  configure: async (eventsPerSecond: number): Promise<{ eventsPerSecond: number }> => {
    const response = await fetch(`/api/simulator/config?eventsPerSecond=${eventsPerSecond}`, {
      method: 'POST',
    });
    if (!response.ok) {
      throw new ApiError(response.status, 'Failed to configure simulator');
    }
    return response.json();
  },
};

export { ApiError };

