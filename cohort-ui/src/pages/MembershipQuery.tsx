import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { 
  Search, 
  Users,
  Clock,
  AlertCircle,
  CheckCircle,
  Zap,
  Copy,
  ExternalLink
} from 'lucide-react';
import { membershipApi, cohortApi, ApiError } from '../api/client';
import type { MembershipCheckResult, Cohort } from '../types/cohort';
import { useToast } from '../components/Toast';
import Button from '../components/ui/Button';
import Input from '../components/ui/Input';
import Textarea from '../components/ui/Textarea';
import Card from '../components/ui/Card';
import EmptyState from '../components/ui/EmptyState';
import clsx from 'clsx';
import { formatDistanceToNow, format } from 'date-fns';

export default function MembershipQuery() {
  const [userId, setUserId] = useState('');
  const [batchUserIds, setBatchUserIds] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<MembershipCheckResult | null>(null);
  const [batchResults, setBatchResults] = useState<MembershipCheckResult[] | null>(null);
  const [mode, setMode] = useState<'single' | 'batch' | 'cohort'>('single');
  const [queryTime, setQueryTime] = useState<number | null>(null);
  const [cohortId, setCohortId] = useState('');
  const [cohortUserIds, setCohortUserIds] = useState('');
  const [cohortCheckResults, setCohortCheckResults] = useState<Record<string, boolean> | null>(null);
  const [cohortsMap, setCohortsMap] = useState<Record<string, Cohort>>({});
  const toast = useToast();

  // Fetch all cohorts to build name mapping
  useEffect(() => {
    const fetchCohorts = async () => {
      try {
        const cohorts = await cohortApi.list();
        const map: Record<string, Cohort> = {};
        cohorts.forEach(cohort => {
          map[cohort.id] = cohort;
        });
        setCohortsMap(map);
      } catch (err) {
        console.error('Failed to fetch cohorts for name mapping:', err);
      }
    };
    fetchCohorts();
  }, []);

  const handleSingleQuery = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!userId.trim()) return;

    setLoading(true);
    setError(null);
    setResult(null);
    setBatchResults(null);

    const startTime = performance.now();

    try {
      const data = await membershipApi.check(userId.trim());
      setResult(data);
      setQueryTime(performance.now() - startTime);
      if (data.cohorts.length === 0) {
        toast.info('User is not a member of any cohorts');
      } else {
        toast.success(`Found ${data.cohorts.length} cohort membership(s)`);
      }
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
        toast.error(err.message);
      } else {
        setError('Failed to query membership');
        toast.error('Failed to query membership');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleBatchQuery = async (e: React.FormEvent) => {
    e.preventDefault();
    const ids = batchUserIds.split(/[\n,]/).map(s => s.trim()).filter(Boolean);
    if (ids.length === 0) return;

    setLoading(true);
    setError(null);
    setResult(null);
    setBatchResults(null);

    const startTime = performance.now();

    try {
      if (ids.length > 100) {
        setError('Maximum 100 users per batch');
        toast.warning('Maximum 100 users per batch');
        setLoading(false);
        return;
      }
      const data = await membershipApi.checkBatch(ids);
      setBatchResults(data);
      setQueryTime(performance.now() - startTime);
      const totalMemberships = data.reduce((sum, r) => sum + r.cohorts.length, 0);
      toast.success(`Checked ${ids.length} users, found ${totalMemberships} total memberships`);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
        toast.error(err.message);
      } else {
        setError('Failed to query memberships');
        toast.error('Failed to query memberships');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleCohortCheck = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!cohortId.trim() || !cohortUserIds.trim()) return;
    const ids = cohortUserIds.split(/[\n,]/).map(s => s.trim()).filter(Boolean);
    if (ids.length === 0) return;

    setLoading(true);
    setError(null);
    setCohortCheckResults(null);
    setResult(null);
    setBatchResults(null);

    const startTime = performance.now();

    try {
      if (ids.length > 100) {
        setError('Maximum 100 users per batch');
        toast.warning('Maximum 100 users per batch');
        setLoading(false);
        return;
      }
      const data = await membershipApi.batchCheckCohort(cohortId.trim(), ids);
      setCohortCheckResults(data);
      setQueryTime(performance.now() - startTime);
      const memberCount = Object.values(data).filter(Boolean).length;
      toast.success(`Checked ${ids.length} users, ${memberCount} are members`);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
        toast.error(err.message);
      } else {
        setError('Failed to check cohort membership');
        toast.error('Failed to check cohort membership');
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="space-y-8 animate-fade-in">
      {/* Header */}
      <div className="flex-1">
        <div className="flex items-center gap-3 mb-3">
          <div className="p-3 rounded-xl bg-gradient-to-br from-electric-500/20 to-mint-500/20 shadow-lg shadow-electric-500/10">
            <Search className="w-7 h-7 text-electric-400" strokeWidth={2} />
          </div>
          <h1 className="text-4xl font-bold text-carbon-50 tracking-tight">Membership Query</h1>
        </div>
        <p className="text-carbon-400 text-base leading-relaxed max-w-2xl">
          Check which cohorts users belong to, perform batch queries, or verify membership for specific cohorts
        </p>
      </div>

      {/* Mode Tabs */}
      <div className="inline-flex gap-1.5 p-1.5 bg-carbon-850/60 rounded-xl border border-carbon-800/50 shadow-sm">
        <button
          onClick={() => { setMode('single'); setResult(null); setBatchResults(null); setCohortCheckResults(null); setError(null); }}
          className={clsx(
            'px-5 py-2.5 rounded-lg text-sm font-semibold transition-all duration-200 active:scale-[0.98]',
            mode === 'single'
              ? 'bg-electric-500/20 text-electric-300 border border-electric-500/30 shadow-lg shadow-electric-500/10'
              : 'text-carbon-400 hover:text-carbon-200 hover:bg-carbon-800/40 border border-transparent'
          )}
        >
          Single User
        </button>
        <button
          onClick={() => { setMode('batch'); setResult(null); setBatchResults(null); setCohortCheckResults(null); setError(null); }}
          className={clsx(
            'px-5 py-2.5 rounded-lg text-sm font-semibold transition-all duration-200 active:scale-[0.98]',
            mode === 'batch'
              ? 'bg-electric-500/20 text-electric-300 border border-electric-500/30 shadow-lg shadow-electric-500/10'
              : 'text-carbon-400 hover:text-carbon-200 hover:bg-carbon-800/40 border border-transparent'
          )}
        >
          Batch Query
        </button>
        <button
          onClick={() => { setMode('cohort'); setResult(null); setBatchResults(null); setCohortCheckResults(null); setError(null); }}
          className={clsx(
            'px-5 py-2.5 rounded-lg text-sm font-semibold transition-all duration-200 active:scale-[0.98]',
            mode === 'cohort'
              ? 'bg-electric-500/20 text-electric-300 border border-electric-500/30 shadow-lg shadow-electric-500/10'
              : 'text-carbon-400 hover:text-carbon-200 hover:bg-carbon-800/40 border border-transparent'
          )}
        >
          Check Cohort
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Query Form */}
        <Card>
          <h2 className="text-xl font-bold text-carbon-100 mb-6 flex items-center gap-3">
            <div className="p-2 rounded-lg bg-electric-500/15">
              <Search className="w-6 h-6 text-electric-400" />
            </div>
            {mode === 'single' ? 'Query User' : mode === 'batch' ? 'Batch Query' : 'Check Cohort Membership'}
          </h2>

          {mode === 'cohort' ? (
            <form onSubmit={handleCohortCheck} className="space-y-4">
              <Input
                label="Cohort ID"
                  value={cohortId}
                  onChange={(e) => setCohortId(e.target.value)}
                  placeholder="Enter cohort ID..."
                className="font-mono"
                />
              <Textarea
                label="User IDs (one per line or comma-separated)"
                  value={cohortUserIds}
                  onChange={(e) => setCohortUserIds(e.target.value)}
                  placeholder="user1&#10;user2&#10;user3"
                  rows={6}
                helperText="Max 100 users per batch (comma or newline separated)"
                className="font-mono"
              />
              <Button
                type="submit"
                variant="primary"
                disabled={loading || !cohortId.trim() || !cohortUserIds.trim()}
                isLoading={loading}
                leftIcon={<Zap className="w-4 h-4" />}
                className="w-full"
              >
                Check Membership
              </Button>
            </form>
          ) : mode === 'single' ? (
            <form onSubmit={handleSingleQuery} className="space-y-4">
              <Input
                label="User ID"
                  value={userId}
                  onChange={(e) => setUserId(e.target.value)}
                  placeholder="Enter user ID..."
                className="font-mono"
                />
              <Button
                type="submit"
                variant="primary"
                disabled={loading || !userId.trim()}
                isLoading={loading}
                leftIcon={<Zap className="w-5 h-5" />}
                className="w-full"
              >
                Check Membership
              </Button>
            </form>
          ) : (
            <form onSubmit={handleBatchQuery} className="space-y-4">
              <Textarea
                label="User IDs (one per line or comma-separated)"
                  value={batchUserIds}
                  onChange={(e) => setBatchUserIds(e.target.value)}
                  placeholder="user1&#10;user2&#10;user3"
                  rows={6}
                helperText="Max 100 users per batch (comma or newline separated)"
                className="font-mono"
              />
              <Button
                type="submit"
                variant="primary"
                disabled={loading || !batchUserIds.trim()}
                isLoading={loading}
                leftIcon={<Zap className="w-4 h-4" />}
                className="w-full"
              >
                Check Memberships
              </Button>
            </form>
          )}
        </Card>

        {/* Results */}
        <Card>
          <h2 className="text-xl font-bold text-carbon-100 mb-6 flex items-center gap-3">
            <div className="p-2 rounded-lg bg-mint-500/15">
              <Users className="w-6 h-6 text-mint-400" />
            </div>
            Results
          </h2>

          {error && (
            <div className="p-4 bg-coral-500/10 border border-coral-500/30 rounded-xl flex items-center gap-3 mb-4">
              <AlertCircle className="w-5 h-5 text-coral-400 shrink-0" />
              <p className="text-coral-300">{error}</p>
            </div>
          )}

          {queryTime !== null && (result || batchResults || cohortCheckResults) && (
            <div className="mb-4 flex items-center gap-2 text-sm text-carbon-400">
              <Clock className="w-4 h-4" />
              Query completed in <span className="text-mint-400 font-mono">{queryTime.toFixed(2)}ms</span>
            </div>
          )}

          {result && (
            <div className="space-y-4 animate-fade-in">
              <div className="p-4 bg-carbon-800/50 rounded-xl">
                <p className="text-sm text-carbon-400 mb-1">User ID</p>
                <p className="font-mono text-carbon-100">{result.userId}</p>
              </div>

              {result.cohorts.length > 0 ? (
                <div>
                  <p className="text-sm text-carbon-400 mb-3 flex items-center gap-2">
                    <CheckCircle className="w-4 h-4 text-mint-400" />
                    Member of {result.cohorts.length} cohort(s)
                  </p>
                  <div className="space-y-2">
                    {result.memberships?.map((membership) => (
                      <div
                        key={membership.cohortId}
                        className="p-3 bg-mint-500/10 border border-mint-500/30 rounded-xl group hover:bg-mint-500/20 transition-colors"
                      >
                        <div className="flex items-center justify-between mb-2">
                          <Link
                            to={`/cohorts/${membership.cohortId}`}
                            className="text-sm text-mint-400 hover:text-mint-300 flex items-center gap-2"
                          >
                            <span className="font-semibold">{membership.cohortName || cohortsMap[membership.cohortId]?.name || membership.cohortId}</span>
                            {(membership.cohortName || cohortsMap[membership.cohortId]?.name) && (
                              <span className="text-xs text-carbon-500 font-mono">({membership.cohortId.substring(0, 8)}...)</span>
                            )}
                            <ExternalLink className="w-3 h-3 opacity-0 group-hover:opacity-100 transition-opacity" />
                          </Link>
                          <button
                            onClick={() => {
                              navigator.clipboard.writeText(membership.cohortId);
                              toast.success('Cohort ID copied');
                            }}
                            className="p-1 rounded text-carbon-500 hover:text-carbon-300 opacity-0 group-hover:opacity-100 transition-opacity"
                            title="Copy Cohort ID"
                            aria-label="Copy Cohort ID"
                          >
                            <Copy className="w-3 h-3" />
                          </button>
                        </div>
                        {membership.expiresAt && (
                          <div className="flex items-center gap-2 text-xs text-carbon-500">
                            <Clock className="w-3 h-3" />
                            <span>Expires {formatDistanceToNow(new Date(membership.expiresAt), { addSuffix: true })}</span>
                            <span className="text-carbon-600">•</span>
                            <span>{format(new Date(membership.expiresAt), 'MMM d, yyyy HH:mm')}</span>
                          </div>
                        )}
                        {!membership.expiresAt && (
                          <div className="flex items-center gap-2 text-xs text-carbon-500">
                            <Clock className="w-3 h-3" />
                            <span>Permanent membership</span>
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              ) : (
                <div className="text-center py-8">
                  <Users className="w-12 h-12 text-carbon-600 mx-auto mb-3" />
                  <p className="text-carbon-400">User is not a member of any active cohorts</p>
                </div>
              )}
            </div>
          )}

          {batchResults && (
            <div className="space-y-3 animate-fade-in max-h-96 overflow-y-auto">
              {batchResults.map((r) => (
                <div 
                  key={r.userId} 
                  className="group p-4 bg-carbon-800/50 rounded-xl animate-slide-up border border-carbon-700/50 hover:border-carbon-600 transition-colors"
                >
                  <div className="flex items-center justify-between mb-2">
                    <div className="flex items-center gap-2">
                      <span className="font-mono text-sm text-carbon-100">{r.userId}</span>
                      <button
                        onClick={() => {
                          navigator.clipboard.writeText(r.userId);
                          toast.success('User ID copied');
                        }}
                        className="p-1 rounded text-carbon-500 hover:text-carbon-300 opacity-0 group-hover:opacity-100 transition-opacity"
                        title="Copy User ID"
                        aria-label="Copy User ID"
                      >
                        <Copy className="w-3 h-3" />
                      </button>
                    </div>
                    <span className={clsx(
                      'px-2 py-0.5 rounded text-xs font-medium',
                      r.cohorts.length > 0 
                        ? 'bg-mint-500/20 text-mint-400'
                        : 'bg-carbon-700 text-carbon-400'
                    )}>
                      {r.cohorts.length} cohort(s)
                    </span>
                  </div>
                  {r.cohorts.length > 0 && (
                    <div className="space-y-1.5">
                      {r.memberships?.map((m) => (
                        <div key={m.cohortId} className="flex items-center justify-between p-2 bg-carbon-900/50 rounded-lg">
                          <Link
                            to={`/cohorts/${m.cohortId}`}
                            className="text-xs text-mint-400 hover:text-mint-300 flex items-center gap-1"
                          >
                            <span className="font-semibold">{m.cohortName || cohortsMap[m.cohortId]?.name || m.cohortId.substring(0, 20)}</span>
                            {(m.cohortName || cohortsMap[m.cohortId]?.name) && (
                              <span className="text-[10px] text-carbon-500 font-mono">({m.cohortId.substring(0, 8)}...)</span>
                            )}
                            <ExternalLink className="w-3 h-3" />
                          </Link>
                          {m.expiresAt && (
                            <span className="text-xs text-carbon-500">
                              {formatDistanceToNow(new Date(m.expiresAt), { addSuffix: true })}
                            </span>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}

          {cohortCheckResults && (
            <div className="space-y-3 animate-fade-in max-h-96 overflow-y-auto">
              {Object.entries(cohortCheckResults).map(([userId, isMember], idx) => (
                <div
                  key={userId}
                  className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/50 hover:border-carbon-600 transition-colors animate-slide-up flex items-center justify-between"
                  style={{ animationDelay: `${idx * 30}ms` }}
                >
                  <div className="flex items-center gap-3">
                    {isMember ? (
                      <CheckCircle className="w-5 h-5 text-mint-400" />
                    ) : (
                      <AlertCircle className="w-5 h-5 text-carbon-500" />
                    )}
                    <span className="font-mono text-sm text-carbon-100">{userId}</span>
                  </div>
                  <span className={clsx(
                    'px-2 py-1 rounded text-xs font-medium',
                    isMember
                      ? 'bg-mint-500/20 text-mint-400'
                      : 'bg-carbon-700 text-carbon-400'
                  )}>
                    {isMember ? 'Member' : 'Not a member'}
                  </span>
                </div>
              ))}
            </div>
          )}

          {!result && !batchResults && !cohortCheckResults && !error && (
            <EmptyState
              icon={<Search className="w-12 h-12" />}
              title={mode === 'cohort' 
                  ? 'Enter a cohort ID and user IDs to check membership'
                  : 'Enter a user ID to check their cohort membership'}
            />
          )}
        </Card>
      </div>

      {/* API Info */}
      <Card>
        <h3 className="text-lg font-semibold text-carbon-100 mb-4">API Endpoints</h3>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-sm">
          <div className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/30">
            <p className="text-carbon-400 mb-2 font-medium">Single User Query</p>
            <code className="font-mono text-electric-400 text-xs">
              GET /api/v1/users/{'{userId}'}/cohorts
            </code>
          </div>
          <div className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/30">
            <p className="text-carbon-400 mb-2 font-medium">Batch Query</p>
            <code className="font-mono text-electric-400 text-xs">
              POST /api/v1/memberships/batch
            </code>
          </div>
        </div>
      </Card>
    </div>
  );
}

