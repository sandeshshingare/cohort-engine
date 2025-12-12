import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { 
  ArrowLeft,
  Plus,
  Trash2,
  Zap,
  AlertCircle,
  Check,
  Info,
  HelpCircle,
  ChevronDown,
  Clock,
  Layers
} from 'lucide-react';
import { cohortApi, ApiError } from '../api/client';
import { useToast } from '../components/Toast';
import { eventsApi, EventInfo, FieldInfo } from '../api/events';
import Button from '../components/ui/Button';
import Input from '../components/ui/Input';
import Textarea from '../components/ui/Textarea';
import Card from '../components/ui/Card';
import type { 
  CohortDefinition, 
  Rule, 
  EventGroup, 
  Window, 
  Filter, 
  Condition,
  WindowType,
  TimeUnit,
  FilterOp,
  AggregateFunc,
  CompareOp,
  MatchType
} from '../types/cohort';
import clsx from 'clsx';

const WINDOW_TYPES: WindowType[] = ['tumbling', 'sliding', 'session'];
const TIME_UNITS: TimeUnit[] = ['minutes', 'hours', 'days', 'seconds'];
const FILTER_OPS: { value: FilterOp; label: string }[] = [
  { value: '=', label: '=' },
  { value: '!=', label: '≠' },
  { value: '>', label: '>' },
  { value: '>=', label: '≥' },
  { value: '<', label: '<' },
  { value: '<=', label: '≤' },
  { value: 'in', label: 'in' },
  { value: 'is_null', label: 'is null' },
  { value: 'is_not_null', label: 'is not null' },
];
const AGGREGATE_FUNCS: AggregateFunc[] = ['count', 'sum', 'avg', 'min', 'max'];
const COMPARE_OPS: { value: CompareOp; label: string }[] = [
  { value: '>=', label: '≥' },
  { value: '>', label: '>' },
  { value: '=', label: '=' },
  { value: '<', label: '<' },
  { value: '<=', label: '≤' },
];

const DEFAULT_CONDITION: Condition = { fn: 'count', op: '>=', value: 1 };
const DEFAULT_WINDOW: Window = { type: 'tumbling', size: 5, unit: 'minutes' };

function FieldHint({ fields, selectedField }: { fields: FieldInfo[], selectedField?: string }) {
  if (fields.length === 0) return null;
  
  const numericFields = fields.filter(f => ['INT', 'DECIMAL', 'LONG', 'DOUBLE', 'FLOAT'].includes(f.type));
  
  return (
    <div className="mt-2 p-3 bg-carbon-800/50 rounded-lg border border-carbon-700">
      <div className="flex items-center gap-2 text-xs text-carbon-400 mb-2">
        <Info className="w-3 h-3" />
        Available fields for this event:
      </div>
      <div className="flex flex-wrap gap-1">
        {fields.map(f => (
          <span 
            key={f.name}
            className={clsx(
              'px-2 py-0.5 rounded text-xs font-mono cursor-help',
              selectedField === f.name 
                ? 'bg-mint-500/20 text-mint-400 border border-mint-500/30'
                : 'bg-carbon-700 text-carbon-300'
            )}
            title={`${f.type}: ${f.description}`}
          >
            {f.name}
            <span className="ml-1 opacity-50 text-[10px]">{f.type}</span>
          </span>
        ))}
      </div>
      {numericFields.length > 0 && (
        <p className="text-[10px] text-carbon-500 mt-2">
          Numeric fields (for sum/avg/min/max): {numericFields.map(f => f.name).join(', ')}
        </p>
      )}
    </div>
  );
}

export default function CreateCohort() {
  const navigate = useNavigate();
  const toast = useToast();
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState(false);

  // Event schema cache
  const [events, setEvents] = useState<EventInfo[]>([]);
  const [eventFields, setEventFields] = useState<Record<string, FieldInfo[]>>({});
  const [loadingEvents, setLoadingEvents] = useState(true);

  // Form state
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [ttlMinutes, setTtlMinutes] = useState<number | ''>('');
  const [window, setWindow] = useState<Window>({ ...DEFAULT_WINDOW });
  const [groups, setGroups] = useState<EventGroup[]>([]);
  const [ruleMatch, setRuleMatch] = useState<MatchType>('all');

  // Fetch available events on mount
  useEffect(() => {
    const fetchEvents = async () => {
      try {
        const evts = await eventsApi.list();
        setEvents(evts);
        
        // Build fields map
        const fieldsMap: Record<string, FieldInfo[]> = {};
        for (const evt of evts) {
          fieldsMap[evt.name] = evt.fields;
        }
        setEventFields(fieldsMap);
        
        // Initialize with first event
        if (evts.length > 0) {
          setGroups([{ event: evts[0].name, having: [{ ...DEFAULT_CONDITION }] }]);
        }
      } catch (e) {
        console.error('Failed to fetch events:', e);
        // Fallback to hardcoded events
        setEvents([
          { name: 'bill_payment', displayName: 'Bill Payment', fields: [] },
          { name: 'game_event', displayName: 'Game Event', fields: [] },
          { name: 'reward_redemption', displayName: 'Reward Redemption', fields: [] },
          { name: 'referral_completed', displayName: 'Referral Completed', fields: [] },
        ]);
        setGroups([{ event: 'bill_payment', having: [{ ...DEFAULT_CONDITION }] }]);
      } finally {
        setLoadingEvents(false);
      }
    };
    fetchEvents();
  }, []);

  const getFieldsForEvent = (eventType: string): FieldInfo[] => {
    return eventFields[eventType] || [];
  };

  const updateGroup = (idx: number, updates: Partial<EventGroup>) => {
    setGroups(groups.map((g, i) => i === idx ? { ...g, ...updates } : g));
  };

  const addGroup = () => {
    const nextEvent = events[groups.length % events.length]?.name || 'bill_payment';
    setGroups([...groups, { event: nextEvent, having: [{ ...DEFAULT_CONDITION }] }]);
  };

  const removeGroup = (idx: number) => {
    if (groups.length > 1) {
      setGroups(groups.filter((_, i) => i !== idx));
    }
  };

  const addFilter = (groupIdx: number) => {
    const group = groups[groupIdx];
    const filters = group.filter || [];
    updateGroup(groupIdx, { filter: [...filters, { field: '', op: '=', value: '' }] });
  };

  const updateFilter = (groupIdx: number, filterIdx: number, updates: Partial<Filter>) => {
    const group = groups[groupIdx];
    const filters = (group.filter || []).map((f, i) => 
      i === filterIdx ? { ...f, ...updates } : f
    );
    updateGroup(groupIdx, { filter: filters });
  };

  const removeFilter = (groupIdx: number, filterIdx: number) => {
    const group = groups[groupIdx];
    updateGroup(groupIdx, { filter: (group.filter || []).filter((_, i) => i !== filterIdx) });
  };

  const addCondition = (groupIdx: number) => {
    const group = groups[groupIdx];
    updateGroup(groupIdx, { having: [...group.having, { ...DEFAULT_CONDITION }] });
  };

  const updateCondition = (groupIdx: number, condIdx: number, updates: Partial<Condition>) => {
    const group = groups[groupIdx];
    updateGroup(groupIdx, {
      having: group.having.map((c, i) => i === condIdx ? { ...c, ...updates } : c)
    });
  };

  const removeCondition = (groupIdx: number, condIdx: number) => {
    const group = groups[groupIdx];
    if (group.having.length > 1) {
      updateGroup(groupIdx, { having: group.having.filter((_, i) => i !== condIdx) });
    }
  };

  // Validate fields before submit
  const validateFields = (): string | null => {
    for (const group of groups) {
      const fields = getFieldsForEvent(group.event);
      const fieldNames = new Set(fields.map(f => f.name));
      
      // Check filter fields
      for (const filter of group.filter || []) {
        if (filter.field && fields.length > 0 && !fieldNames.has(filter.field)) {
          return `Field '${filter.field}' not found in '${group.event}'. Available: ${Array.from(fieldNames).join(', ')}`;
        }
      }
      
      // Check condition fields
      for (const cond of group.having) {
        if (cond.field && fields.length > 0 && !fieldNames.has(cond.field)) {
          return `Field '${cond.field}' not found in '${group.event}'. Available: ${Array.from(fieldNames).join(', ')}`;
        }
      }
    }
    return null;
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    // Client-side validation
    const validationError = validateFields();
    if (validationError) {
      setError(validationError);
      return;
    }

    setSubmitting(true);

    const rule: Rule = {
      window,
      groups,
      match: groups.length > 1 ? ruleMatch : undefined,
    };

    const definition: CohortDefinition = {
      name,
      description: description || undefined,
      rule,
      ttlSeconds: ttlMinutes ? ttlMinutes * 60 : undefined,
    };

    try {
      const cohort = await cohortApi.create(definition);
      setSuccess(true);
      toast.success('Cohort created! Deployment in progress...');
      setTimeout(() => navigate(`/cohorts/${cohort.id}`), 1500);
    } catch (err) {
      console.error('Cohort creation error:', err);
      if (err instanceof ApiError) {
        const details = err.details as { 
          error?: string;
          message?: string;
          details?: Array<{ field?: string; code?: string; message: string }> 
        };
        
        // Check for field errors first
        if (details?.details?.length) {
          const errorMessages = details.details.map(d => {
            if (d.field) {
              return `${d.field}: ${d.message}`;
            }
            return d.message;
          });
          const errorMsg = errorMessages.join('; ');
          setError(errorMsg);
          toast.error(errorMsg);
        } 
        // Use message from error response if available
        else if (details?.message) {
          setError(details.message);
          toast.error(details.message);
        }
        // Fall back to ApiError message
        else if (err.message) {
          setError(err.message);
          toast.error(err.message);
        } else {
          const errorMsg = 'Failed to create cohort';
          setError(errorMsg);
          toast.error(errorMsg);
        }
      } else {
        const errorMsg = err instanceof Error ? err.message : 'Failed to create cohort';
        setError(errorMsg);
        toast.error(errorMsg);
      }
    } finally {
      setSubmitting(false);
    }
  };

  if (success) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="glass-panel p-8 text-center animate-fade-in">
          <div className="w-16 h-16 rounded-full bg-mint-500/20 flex items-center justify-center mx-auto mb-4">
            <Check className="w-8 h-8 text-mint-400" />
          </div>
          <h2 className="text-xl font-semibold text-carbon-100 mb-2">Cohort Created!</h2>
          <p className="text-carbon-400">Redirecting to cohort details...</p>
        </div>
      </div>
    );
  }

  if (loadingEvents) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="text-carbon-400">Loading event schemas...</div>
      </div>
    );
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-8 animate-fade-in max-w-5xl">
      {/* Header */}
      <div className="flex items-start justify-between gap-6">
        <div className="flex-1">
          <div className="flex items-center gap-3 mb-3">
            <div className="p-3 rounded-xl bg-gradient-to-br from-electric-500/20 to-mint-500/20 shadow-lg shadow-electric-500/10">
              <Zap className="w-7 h-7 text-electric-400" strokeWidth={2} />
            </div>
            <h1 className="text-4xl font-bold text-carbon-50 tracking-tight">Create Cohort</h1>
          </div>
          <p className="text-carbon-400 text-base leading-relaxed max-w-2xl">
            Define behavioral rules and conditions to automatically segment users into cohorts in real-time
          </p>
        </div>
        <Button
          type="button"
          variant="secondary"
          onClick={() => navigate(-1)}
          leftIcon={<ArrowLeft className="w-4 h-4" />}
        >
          Back
        </Button>
      </div>

      {error && (
        <Card className="border-coral-500/50 bg-coral-500/10">
          <div className="flex items-start gap-3">
          <AlertCircle className="w-5 h-5 text-coral-400 shrink-0 mt-0.5" />
          <div>
            <p className="text-coral-300 font-medium">Validation Error</p>
            <p className="text-coral-300/80 text-sm mt-1">{error}</p>
          </div>
        </div>
        </Card>
      )}

      {/* Basic Info */}
      <Card>
        <div className="flex items-center gap-3 mb-7">
          <div className="p-2.5 rounded-xl bg-gradient-to-br from-electric-500/20 to-electric-600/10 shadow-sm">
            <Info className="w-5 h-5 text-electric-400" strokeWidth={2} />
          </div>
          <h2 className="text-2xl font-bold text-carbon-50 tracking-tight">Basic Information</h2>
        </div>
        
        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          <Input
            label="Cohort Name"
              value={name}
              onChange={(e) => setName(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, '-'))}
              placeholder="e.g., power-payers"
              required
            helperText="Lowercase letters, numbers, and hyphens only"
            className="font-mono"
          />

          <Input
            label="Membership TTL (minutes)"
              type="number"
              value={ttlMinutes}
              onChange={(e) => setTtlMinutes(e.target.value ? parseInt(e.target.value) : '')}
              placeholder="Leave empty for permanent"
              min={1}
              max={43200}
            helperText="Optional: Set expiration time for membership"
            />
        </div>

        <div className="mt-6">
          <Textarea
            label="Description"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="What does this cohort represent?"
            rows={3}
          />
        </div>
      </Card>

      {/* Window Configuration */}
      <Card>
        <div className="flex items-center gap-3 mb-7">
          <div className="p-2.5 rounded-xl bg-gradient-to-br from-mint-500/20 to-mint-600/10 shadow-sm">
            <Clock className="w-5 h-5 text-mint-400" strokeWidth={2} />
          </div>
          <div className="flex-1">
            <h2 className="text-2xl font-bold text-carbon-50 tracking-tight">Time Window</h2>
            <p className="text-sm text-carbon-500 mt-1">
              Define the time period to analyze events (e.g., last 5 minutes, last 1 hour)
            </p>
          </div>
        </div>
        
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          <div>
            <label className="block text-sm font-medium text-carbon-300 mb-2">Window Type</label>
            <div className="relative">
              <select
                value={window.type}
                onChange={(e) => setWindow({ ...window, type: e.target.value as WindowType })}
                className="w-full appearance-none px-4 py-2.5 bg-carbon-800/50 border border-carbon-700 rounded-xl text-carbon-100 focus:outline-none focus:border-electric-500/50 cursor-pointer"
              >
                {WINDOW_TYPES.map(t => (
                  <option key={t} value={t}>{t}</option>
                ))}
              </select>
              <ChevronDown className="absolute right-3 top-1/2 -translate-y-1/2 w-4 h-4 text-carbon-500 pointer-events-none" />
            </div>
          </div>

          <div>
            <label className="block text-sm font-medium text-carbon-300 mb-2">Size</label>
            <input
              type="number"
              value={window.size}
              onChange={(e) => setWindow({ ...window, size: parseInt(e.target.value) || 1 })}
              min={1}
              className="w-full px-4 py-2.5 bg-carbon-800/50 border border-carbon-700 rounded-xl text-carbon-100 focus:outline-none focus:border-electric-500/50"
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-carbon-300 mb-2">Unit</label>
            <div className="relative">
              <select
                value={window.unit}
                onChange={(e) => setWindow({ ...window, unit: e.target.value as TimeUnit })}
                className="w-full appearance-none px-4 py-2.5 bg-carbon-800/50 border border-carbon-700 rounded-xl text-carbon-100 focus:outline-none focus:border-electric-500/50 cursor-pointer"
              >
                {TIME_UNITS.map(u => (
                  <option key={u} value={u}>{u}</option>
                ))}
              </select>
              <ChevronDown className="absolute right-3 top-1/2 -translate-y-1/2 w-4 h-4 text-carbon-500 pointer-events-none" />
            </div>
          </div>
        </div>

        {window.type === 'sliding' && (
          <div className="w-1/3">
            <label className="block text-sm font-medium text-carbon-300 mb-2">Slide Interval</label>
            <input
              type="number"
              value={window.slide || ''}
              onChange={(e) => setWindow({ ...window, slide: parseInt(e.target.value) || undefined })}
              min={1}
              max={window.size}
              placeholder="Slide size"
              className="w-full px-4 py-2.5 bg-carbon-800/50 border border-carbon-700 rounded-xl text-carbon-100 placeholder-carbon-500 focus:outline-none focus:border-electric-500/50"
            />
          </div>
        )}
      </Card>

      {/* Event Groups */}
      <div className="space-y-6">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-xl bg-gradient-to-br from-violet-500/20 to-violet-600/10 shadow-sm">
              <Layers className="w-5 h-5 text-violet-400" strokeWidth={2} />
            </div>
            <div>
              <h2 className="text-2xl font-bold text-carbon-50 tracking-tight">Event Groups</h2>
              <p className="text-sm text-carbon-500 mt-1">
                Define events and conditions that users must meet to join this cohort
              </p>
            </div>
          </div>
          {groups.length > 1 && (
            <div className="flex items-center gap-2">
              <span className="text-sm text-carbon-400">Match groups:</span>
              <div className="flex gap-1">
                {(['all', 'any'] as const).map(m => (
                  <button
                    key={m}
                    type="button"
                    onClick={() => setRuleMatch(m)}
                    className={clsx(
                      'px-3 py-1 rounded-lg text-sm font-medium transition-colors',
                      ruleMatch === m
                        ? 'bg-electric-500/20 text-electric-400 border border-electric-500/30'
                        : 'text-carbon-400 bg-carbon-800 hover:text-carbon-300'
                    )}
                    title={m === 'all' ? 'User must match ALL groups' : 'User must match ANY group'}
                  >
                    {m.toUpperCase()}
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>

        {groups.map((group, groupIdx) => {
          const fields = getFieldsForEvent(group.event);
          
          return (
            <div key={groupIdx} className="glass-panel p-6 space-y-4 border-l-2 border-electric-500">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-3 flex-1">
                  <span className="w-8 h-8 rounded-full bg-electric-500/20 text-electric-400 flex items-center justify-center text-sm font-bold shrink-0">
                    {groupIdx + 1}
                  </span>
                  <div className="flex-1">
                    <label className="block text-xs text-carbon-500 mb-1">Event Type</label>
                    <div className="relative">
                      <select
                        value={group.event}
                        onChange={(e) => updateGroup(groupIdx, { event: e.target.value })}
                        className="w-full appearance-none pl-4 pr-10 py-2 bg-carbon-800 border border-carbon-700 rounded-xl text-carbon-100 focus:outline-none focus:border-electric-500/50 cursor-pointer"
                      >
                        {events.map(e => (
                          <option key={e.name} value={e.name}>{e.displayName || e.name}</option>
                        ))}
                      </select>
                      <ChevronDown className="absolute right-3 top-1/2 -translate-y-1/2 w-4 h-4 text-carbon-500 pointer-events-none" />
                    </div>
                  </div>
                  {fields.length > 0 && (
                    <div className="shrink-0">
                      <span className="text-xs text-carbon-500 flex items-center gap-1" title={`${fields.length} fields available for filtering`}>
                        <HelpCircle className="w-3 h-3" />
                        {fields.length} fields
                      </span>
                    </div>
                  )}
                </div>

                {groups.length > 1 && (
                  <button
                    type="button"
                    onClick={() => removeGroup(groupIdx)}
                    className="p-2 rounded-lg text-carbon-400 hover:text-coral-400 hover:bg-carbon-800 transition-colors shrink-0 ml-2"
                    title="Remove this event group"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                )}
              </div>

              {/* Show available fields */}
              {fields.length > 0 && (
                <FieldHint fields={fields} />
              )}

              {/* Filters */}
              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <div className="flex items-center gap-1">
                      <span className="text-sm text-carbon-400 font-medium">Filters (WHERE)</span>
                      <div className="group relative">
                        <Info className="w-3 h-3 text-carbon-600 cursor-help" />
                        <div className="absolute left-0 bottom-full mb-2 hidden group-hover:block z-10 w-64 p-2 bg-carbon-800 border border-carbon-700 rounded-lg text-xs text-carbon-300 shadow-lg">
                          Filter events before aggregation. Only events matching these conditions will be considered.
                        </div>
                      </div>
                    </div>
                    {(group.filter || []).length > 1 && (
                      <div className="flex items-center gap-1 ml-2">
                        <span className="text-xs text-carbon-500">Match:</span>
                        {(['all', 'any'] as const).map(m => (
                          <button
                            key={m}
                            type="button"
                            onClick={() => updateGroup(groupIdx, { match: m })}
                            className={clsx(
                              'px-2 py-0.5 rounded text-xs font-medium transition-colors',
                              (group.match || 'all') === m
                                ? 'bg-electric-500/20 text-electric-400 border border-electric-500/30'
                                : 'text-carbon-500 bg-carbon-800 hover:text-carbon-400'
                            )}
                            title={m === 'all' ? 'All filters must match' : 'Any filter can match'}
                          >
                            {m.toUpperCase()}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => addFilter(groupIdx)}
                    className="text-xs text-electric-400 hover:text-electric-300 flex items-center gap-1 transition-colors"
                    title="Add a filter condition"
                  >
                    <Plus className="w-3 h-3" /> Add Filter
                  </button>
                </div>
                
                {(group.filter || []).length === 0 ? (
                  <div className="text-xs text-carbon-600 italic py-2">
                    No filters - all events of this type will be considered
                  </div>
                ) : (
                  (group.filter || []).map((filter, filterIdx) => (
                    <div key={filterIdx} className="flex items-center gap-2 p-2 bg-carbon-800/30 rounded-lg">
                      <div className="relative flex-1">
                        <input
                          type="text"
                          value={filter.field}
                          onChange={(e) => updateFilter(groupIdx, filterIdx, { field: e.target.value })}
                          placeholder="Field name"
                          list={`fields-${groupIdx}-${filterIdx}`}
                          className="w-full px-3 py-2 bg-carbon-800/50 border border-carbon-700 rounded-lg text-carbon-100 text-sm font-mono placeholder-carbon-500 focus:outline-none focus:border-electric-500/50"
                        />
                        <datalist id={`fields-${groupIdx}-${filterIdx}`}>
                          {fields.map(f => (
                            <option key={f.name} value={f.name}>{f.description || f.name}</option>
                          ))}
                        </datalist>
                      </div>
                      <select
                        value={filter.op}
                        onChange={(e) => updateFilter(groupIdx, filterIdx, { op: e.target.value as FilterOp })}
                        className="px-3 py-2 bg-carbon-800/50 border border-carbon-700 rounded-lg text-carbon-100 text-sm focus:outline-none focus:border-electric-500/50"
                        title="Filter operator"
                      >
                        {FILTER_OPS.map(o => (
                          <option key={o.value} value={o.value}>{o.label}</option>
                        ))}
                      </select>
                      {!['is_null', 'is_not_null'].includes(filter.op) && (
                        <input
                          type="text"
                          value={filter.value as string}
                          onChange={(e) => updateFilter(groupIdx, filterIdx, { value: e.target.value })}
                          placeholder="Value"
                          className="flex-1 px-3 py-2 bg-carbon-800/50 border border-carbon-700 rounded-lg text-carbon-100 text-sm placeholder-carbon-500 focus:outline-none focus:border-electric-500/50"
                        />
                      )}
                      <button
                        type="button"
                        onClick={() => removeFilter(groupIdx, filterIdx)}
                        className="p-2 text-carbon-500 hover:text-coral-400 transition-colors shrink-0"
                        title="Remove filter"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  ))
                )}
              </div>

              {/* Conditions (HAVING) */}
              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <div className="flex items-center gap-1">
                      <span className="text-sm text-carbon-400 font-medium">Conditions (HAVING)</span>
                      <div className="group relative">
                        <Info className="w-3 h-3 text-carbon-600 cursor-help" />
                        <div className="absolute left-0 bottom-full mb-2 hidden group-hover:block z-10 w-64 p-2 bg-carbon-800 border border-carbon-700 rounded-lg text-xs text-carbon-300 shadow-lg">
                          Aggregate conditions that must be met after grouping events. For example: count {'>='} 5 or sum(amount) {'>'} 100
                        </div>
                      </div>
                    </div>
                    {group.having.length > 1 && (
                      <div className="flex items-center gap-1 ml-2">
                        <span className="text-xs text-carbon-500">Match:</span>
                        {(['all', 'any'] as const).map(m => {
                          // Use group match for conditions if no explicit condition match exists
                          const currentMatch = group.match || 'all';
                          return (
                            <button
                              key={m}
                              type="button"
                              onClick={() => updateGroup(groupIdx, { match: m })}
                              className={clsx(
                                'px-2 py-0.5 rounded text-xs font-medium transition-colors',
                                currentMatch === m
                                  ? 'bg-mint-500/20 text-mint-400 border border-mint-500/30'
                                  : 'text-carbon-500 bg-carbon-800 hover:text-carbon-400'
                              )}
                              title={m === 'all' ? 'All conditions must be met' : 'Any condition can be met'}
                            >
                              {m.toUpperCase()}
                            </button>
                          );
                        })}
                      </div>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => addCondition(groupIdx)}
                    className="text-xs text-mint-400 hover:text-mint-300 flex items-center gap-1 transition-colors"
                    title="Add an aggregation condition"
                  >
                    <Plus className="w-3 h-3" /> Add Condition
                  </button>
                </div>
                
                {group.having.map((cond, condIdx) => (
                  <div key={condIdx} className="flex items-center gap-2 p-2 bg-mint-500/5 rounded-lg border border-mint-500/10">
                    <select
                      value={cond.fn}
                      onChange={(e) => updateCondition(groupIdx, condIdx, { fn: e.target.value as AggregateFunc, field: e.target.value === 'count' ? undefined : cond.field })}
                      className="px-3 py-2 bg-mint-500/10 border border-mint-500/30 rounded-lg text-mint-400 text-sm font-medium focus:outline-none focus:border-mint-500/50"
                      title="Aggregation function"
                    >
                      {AGGREGATE_FUNCS.map(f => (
                        <option key={f} value={f}>{f.toUpperCase()}</option>
                      ))}
                    </select>
                    {cond.fn !== 'count' && (
                      <div className="relative w-32">
                        <input
                          type="text"
                          value={cond.field || ''}
                          onChange={(e) => updateCondition(groupIdx, condIdx, { field: e.target.value || undefined })}
                          placeholder="Field"
                          list={`cond-fields-${groupIdx}-${condIdx}`}
                          className="w-full px-3 py-2 bg-carbon-800/50 border border-carbon-700 rounded-lg text-carbon-100 text-sm font-mono placeholder-carbon-500 focus:outline-none focus:border-mint-500/50"
                        />
                        <datalist id={`cond-fields-${groupIdx}-${condIdx}`}>
                          {fields.filter(f => ['INT', 'DECIMAL', 'LONG', 'DOUBLE', 'FLOAT'].includes(f.type)).map(f => (
                            <option key={f.name} value={f.name}>{f.type}: {f.description || f.name}</option>
                          ))}
                        </datalist>
                      </div>
                    )}
                    <select
                      value={cond.op}
                      onChange={(e) => updateCondition(groupIdx, condIdx, { op: e.target.value as CompareOp })}
                      className="px-3 py-2 bg-carbon-800/50 border border-carbon-700 rounded-lg text-carbon-100 text-sm focus:outline-none focus:border-mint-500/50"
                      title="Comparison operator"
                    >
                      {COMPARE_OPS.map(o => (
                        <option key={o.value} value={o.value}>{o.label}</option>
                      ))}
                    </select>
                    <input
                      type="number"
                      value={cond.value}
                      onChange={(e) => updateCondition(groupIdx, condIdx, { value: parseFloat(e.target.value) || 0 })}
                      placeholder="Value"
                      className="w-24 px-3 py-2 bg-carbon-800/50 border border-carbon-700 rounded-lg text-carbon-100 text-sm focus:outline-none focus:border-mint-500/50"
                    />
                    {group.having.length > 1 && (
                      <button
                        type="button"
                        onClick={() => removeCondition(groupIdx, condIdx)}
                        className="p-2 text-carbon-500 hover:text-coral-400 transition-colors shrink-0"
                        title="Remove condition"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    )}
                  </div>
                ))}
              </div>
            </div>
          );
        })}

        <button
          type="button"
          onClick={addGroup}
          className="w-full py-3 border-2 border-dashed border-carbon-700 rounded-xl text-carbon-400 hover:text-carbon-200 hover:border-electric-500/50 transition-colors flex items-center justify-center gap-2 group"
        >
          <Plus className="w-4 h-4 group-hover:text-electric-400 transition-colors" />
          <span className="font-medium">Add Another Event</span>
          <span className="text-xs text-carbon-600 group-hover:text-carbon-500">
            (Group {groups.length + 1})
          </span>
        </button>
        
        {groups.length === 0 && (
          <div className="glass-panel p-8 text-center border-2 border-dashed border-carbon-700">
            <p className="text-carbon-400 mb-4">No events added yet</p>
            <button
              type="button"
              onClick={addGroup}
              className="btn-primary inline-flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              Add Your First Event
            </button>
          </div>
        )}
      </div>

      {/* Submit */}
      <div className="flex items-center justify-end gap-4 pt-4">
        <Button
          type="button"
          variant="ghost"
          onClick={() => navigate(-1)}
        >
          Cancel
        </Button>
        <Button
          type="submit"
          variant="primary"
          disabled={submitting || !name || groups.length === 0}
          isLoading={submitting}
          leftIcon={<Zap className="w-5 h-5" />}
        >
          Create Cohort
        </Button>
      </div>
    </form>
  );
}
