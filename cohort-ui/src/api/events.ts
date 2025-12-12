const API_BASE = '/api/v1';

export interface FieldInfo {
  name: string;
  type: string;
  description: string;
}

export interface EventInfo {
  name: string;
  displayName: string;
  fields: FieldInfo[];
}

export const eventsApi = {
  list: async (): Promise<EventInfo[]> => {
    const response = await fetch(`${API_BASE}/events`);
    if (!response.ok) {
      throw new Error('Failed to fetch events');
    }
    return response.json();
  },

  getFields: async (eventType: string): Promise<FieldInfo[]> => {
    const response = await fetch(`${API_BASE}/events/${eventType}/fields`);
    if (!response.ok) {
      return [];
    }
    return response.json();
  },
};

