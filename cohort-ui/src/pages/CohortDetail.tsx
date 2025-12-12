import { useEffect, useState } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { 
  ArrowLeft,
  Play, 
  Pause, 
  Trash2, 
  Clock,
  Calendar,
  User,
  Layers,
  Code2,
  Activity,
  RefreshCw,
  AlertCircle,
  Copy,
  Info,
  Settings
} from 'lucide-react';
import { cohortApi } from '../api/client';
import type { Cohort, CohortStatus } from '../types/cohort';
import { STATUS_CONFIG } from '../types/cohort';
import { useToast } from '../components/Toast';
import Card from '../components/ui/Card';
import Badge from '../components/ui/Badge';
import Button from '../components/ui/Button';
import { Tabs, TabsList, TabsTrigger, TabsContent } from '../components/ui/Tabs';
import clsx from 'clsx';
import { format } from 'date-fns';

function StatusBadge({ status }: { status: CohortStatus }) {
  const config = STATUS_CONFIG[status];
  const variantMap: Record<CohortStatus, 'default' | 'success' | 'warning' | 'error' | 'info'> = {
    PENDING: 'default',
    DEPLOYING: 'warning',
    RUNNING: 'success',
    PAUSED: 'info',
    FAILED: 'error',
    DELETED: 'default',
  };
  
  return (
    <Badge variant={variantMap[status]} dot={status === 'RUNNING'}>
      {status === 'DEPLOYING' && <RefreshCw className="w-3 h-3 animate-spin" />}
      {status === 'FAILED' && <AlertCircle className="w-3 h-3" />}
      {config.label}
    </Badge>
  );
}

function RuleViewer({ rule }: { rule: Cohort['rule'] }) {
  const [expanded, setExpanded] = useState(false);

  return (
    <Card>
      <button
        onClick={() => setExpanded(!expanded)}
        className="w-full flex items-center justify-between mb-4"
      >
        <div className="flex items-center gap-3">
          <Code2 className="w-5 h-5 text-electric-400" />
          <span className="font-semibold text-carbon-100">Raw Rule Definition</span>
        </div>
        <Button variant="ghost" size="sm">
          {expanded ? 'Hide' : 'Show'} JSON
        </Button>
      </button>
      
      {expanded && (
        <div className="p-4 bg-carbon-950/50 rounded-lg border border-carbon-700/50">
          <pre className="text-sm font-mono text-carbon-300 overflow-x-auto">
            {JSON.stringify(rule, null, 2)}
          </pre>
        </div>
      )}
    </Card>
  );
}

function RuleVisual({ rule }: { rule: Cohort['rule'] }) {
  return (
    <Card>
      <div className="flex items-center gap-3 mb-6">
        <Layers className="w-5 h-5 text-mint-400" />
        <span className="font-semibold text-carbon-100">Rule Structure</span>
      </div>

      {/* Window */}
      <div className="bg-carbon-800/50 rounded-xl p-4 mb-6 border border-carbon-700/30">
        <p className="text-xs text-carbon-500 uppercase tracking-wide mb-3 font-semibold">Time Window</p>
        <div className="flex items-center gap-4 flex-wrap">
          <Badge variant="info">{rule.window.type}</Badge>
          <span className="text-carbon-200 font-medium">
            {rule.window.size} {rule.window.unit.toLowerCase()}
          </span>
          {rule.window.slide && (
            <span className="text-carbon-500 text-sm">
              (slide: {rule.window.slide} {rule.window.unit.toLowerCase()})
            </span>
          )}
        </div>
      </div>

      {/* Groups */}
      <div className="space-y-4">
        <div className="flex items-center gap-2 mb-4">
          <p className="text-xs text-carbon-500 uppercase tracking-wide font-semibold">Event Groups</p>
          {rule.match && (
            <Badge variant="success">Match: {rule.match.toUpperCase()}</Badge>
          )}
        </div>
        
        {rule.groups.map((group, idx) => (
          <div 
            key={idx} 
            className="bg-carbon-800/50 rounded-xl p-4 border-l-2 border-electric-500"
          >
            <div className="flex items-center gap-3 mb-4">
              <span className="w-6 h-6 rounded-full bg-electric-500/20 text-electric-400 flex items-center justify-center text-xs font-bold">
                {idx + 1}
              </span>
              <span className="font-mono text-carbon-100 font-semibold">{group.event}</span>
              {group.match && (
                <Badge variant="warning">{group.match.toUpperCase()}</Badge>
              )}
            </div>

            {group.filter && group.filter.length > 0 && (
              <div className="mb-4">
                <p className="text-xs text-carbon-500 mb-2 font-medium">Filters (WHERE):</p>
                <div className="flex flex-wrap gap-2">
                  {group.filter.map((f, i) => (
                    <span key={i} className="px-2 py-1 bg-carbon-700 rounded text-xs text-carbon-300 font-mono border border-carbon-600/50">
                      {f.field} {f.op} {JSON.stringify(f.value)}
                    </span>
                  ))}
                </div>
              </div>
            )}

            <div>
              <p className="text-xs text-carbon-500 mb-2 font-medium">Conditions (HAVING):</p>
              <div className="flex flex-wrap gap-2">
                {group.having.map((c, i) => (
                  <span key={i} className="px-2 py-1 bg-mint-500/10 border border-mint-500/30 rounded text-xs text-mint-400 font-mono">
                    {c.fn}({c.field || '*'}) {c.op} {c.value}
                  </span>
                ))}
              </div>
            </div>
          </div>
        ))}
      </div>
    </Card>
  );
}

export default function CohortDetail() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const [cohort, setCohort] = useState<Cohort | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionLoading, setActionLoading] = useState(false);
  const [activeTab, setActiveTab] = useState('overview');
  const toast = useToast();

  const fetchCohort = async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    try {
      const data = await cohortApi.get(id);
      setCohort(data);
    } catch (err) {
      setError('Failed to load cohort');
      console.error(err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchCohort();
  }, [id]);

  const [pendingOperation, setPendingOperation] = useState<'pause' | 'resume' | null>(null);

  const handlePause = async () => {
    if (!id || cohort?.status !== 'RUNNING') return;
    setActionLoading(true);
    setPendingOperation('pause');
    try {
      await cohortApi.pause(id);
      // Immediately update local state to show DEPLOYING status
      setCohort(prev => prev ? { ...prev, status: 'DEPLOYING' as CohortStatus } : null);
      toast.success('Pause operation initiated');
      // Polling will be handled by useEffect when status is DEPLOYING
    } catch (err) {
      console.error(err);
      toast.error('Failed to initiate pause operation');
      setActionLoading(false);
      setPendingOperation(null);
    }
  };

  const handleResume = async () => {
    if (!id || cohort?.status !== 'PAUSED') return;
    setActionLoading(true);
    setPendingOperation('resume');
    try {
      await cohortApi.resume(id);
      // Immediately update local state to show DEPLOYING status
      setCohort(prev => prev ? { ...prev, status: 'DEPLOYING' as CohortStatus } : null);
      toast.success('Resume operation initiated');
      // Polling will be handled by useEffect when status is DEPLOYING
    } catch (err) {
      console.error(err);
      toast.error('Failed to initiate resume operation');
      setActionLoading(false);
      setPendingOperation(null);
    }
  };

  // Poll for status updates when cohort is in DEPLOYING state
  useEffect(() => {
    if (!id || !cohort || cohort.status !== 'DEPLOYING') return;
    
    let attempts = 0;
    const maxAttempts = 30;
    const pollInterval = setInterval(async () => {
      attempts++;
      try {
        const updatedCohort = await cohortApi.get(id);
        setCohort(updatedCohort);
        
        // Stop polling if status is no longer DEPLOYING
        if (updatedCohort.status !== 'DEPLOYING') {
          clearInterval(pollInterval);
          setActionLoading(false);
          
          // Show success message based on pending operation and final status
          if (updatedCohort.status === 'PAUSED' && pendingOperation === 'pause') {
            toast.success('Cohort paused successfully');
          } else if (updatedCohort.status === 'RUNNING' && pendingOperation === 'resume') {
            toast.success('Cohort resumed successfully');
          } else if (updatedCohort.status === 'FAILED') {
            toast.error(updatedCohort.errorMessage || 'Operation failed');
          }
          
          setPendingOperation(null);
        } else if (attempts >= maxAttempts) {
          clearInterval(pollInterval);
          setActionLoading(false);
          setPendingOperation(null);
          toast.warning('Status update timeout - please refresh manually');
        }
      } catch (error) {
        console.error('Failed to poll status:', error);
        if (attempts >= maxAttempts) {
          clearInterval(pollInterval);
          setActionLoading(false);
          setPendingOperation(null);
        }
      }
    }, 2000); // Poll every 2 seconds
    
    return () => clearInterval(pollInterval);
  }, [id, cohort?.status, pendingOperation]);

  const handleDelete = async () => {
    if (!id || !confirm('Are you sure you want to delete this cohort? This action cannot be undone.')) return;
    setActionLoading(true);
    try {
      await cohortApi.delete(id);
      toast.success('Cohort deleted successfully');
      navigate('/cohorts');
    } catch (err) {
      console.error(err);
      toast.error('Failed to delete cohort');
      setActionLoading(false);
    }
  };

  const handleCopyId = () => {
    if (cohort?.id) {
      navigator.clipboard.writeText(cohort.id);
      toast.success('Cohort ID copied to clipboard');
    }
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <RefreshCw className="w-8 h-8 animate-spin text-carbon-500" />
      </div>
    );
  }

  if (error || !cohort) {
    return (
      <Card>
        <div className="text-center py-12">
        <AlertCircle className="w-12 h-12 text-coral-400 mx-auto mb-4" />
          <p className="text-carbon-300 mb-4 text-lg">{error || 'Cohort not found'}</p>
          <Link to="/cohorts">
            <Button variant="primary">Back to cohorts</Button>
        </Link>
      </div>
      </Card>
    );
  }

  return (
    <div className="space-y-8 animate-fade-in">
      {/* Back link */}
      <Button
        variant="secondary"
        onClick={() => navigate('/cohorts')}
        leftIcon={<ArrowLeft className="w-4 h-4" />}
        size="sm"
      >
        Back to Cohorts
      </Button>

      {/* Header */}
      <Card>
        <div className="flex items-start justify-between gap-6">
          <div className="flex items-center gap-5 flex-1">
            <div className="w-20 h-20 rounded-2xl bg-gradient-to-br from-electric-500/25 to-mint-500/25 flex items-center justify-center shadow-lg shadow-electric-500/20 border border-electric-500/20">
              <Activity className="w-10 h-10 text-electric-400" strokeWidth={2} />
            </div>
            <div className="flex-1 min-w-0">
              <div className="flex items-center gap-4 mb-2">
                <h1 className="text-4xl font-bold text-carbon-50 tracking-tight truncate">{cohort.name}</h1>
                <StatusBadge status={cohort.status} />
              </div>
              <p className="text-carbon-400 text-base leading-relaxed">
                {cohort.description || 'No description'}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            {cohort.status === 'RUNNING' && (
              <Button
                variant="warning"
                onClick={handlePause}
                disabled={actionLoading}
                leftIcon={<Pause className="w-4 h-4" />}
              >
                Pause
              </Button>
            )}
            
            {cohort.status === 'PAUSED' && (
              <Button
                variant="success"
                onClick={handleResume}
                disabled={actionLoading}
                leftIcon={<Play className="w-4 h-4" />}
              >
                Resume
              </Button>
            )}
            
            {cohort.status === 'DEPLOYING' && (
              <div className="flex items-center gap-2 px-4 py-2 rounded-lg bg-amber-500/10 border border-amber-500/20">
                <RefreshCw className="w-4 h-4 animate-spin text-amber-400" />
                <span className="text-sm text-amber-400 font-medium">Processing...</span>
              </div>
            )}
            
            <Button
              variant="danger"
              onClick={handleDelete}
              disabled={actionLoading}
              leftIcon={<Trash2 className="w-4 h-4" />}
            >
              Delete
            </Button>

            <Button
              variant="ghost"
              onClick={fetchCohort}
              disabled={actionLoading}
              leftIcon={<RefreshCw className={clsx('w-4 h-4', actionLoading && 'animate-spin')} />}
              aria-label="Refresh cohort"
            >
              Refresh
            </Button>
            <Button
              variant="ghost"
              onClick={handleCopyId}
              leftIcon={<Copy className="w-4 h-4" />}
              aria-label="Copy cohort ID"
            >
              Copy ID
            </Button>
          </div>
        </div>
      </Card>

      {/* Status Messages */}
      {cohort.status === 'DEPLOYING' && (
        <Card className="border-amber-500/50 bg-amber-500/10">
          <div className="flex items-start gap-3">
            <RefreshCw className="w-5 h-5 text-amber-400 shrink-0 mt-0.5 animate-spin" />
            <div className="flex-1">
              <h3 className="text-sm font-semibold text-amber-300 mb-1">Operation in Progress</h3>
              <p className="text-sm text-amber-400">
                The cohort is being {cohort.status === 'DEPLOYING' ? 'updated' : 'processed'}. Status will update automatically when complete.
              </p>
        </div>
      </div>
        </Card>
      )}

      {cohort.status === 'FAILED' && cohort.errorMessage && (
        <Card className="border-coral-500/50 bg-coral-500/10">
          <div className="flex items-start gap-3">
            <AlertCircle className="w-5 h-5 text-coral-400 shrink-0 mt-0.5" />
            <div className="flex-1">
              <h3 className="text-sm font-semibold text-coral-300 mb-1">Operation Failed</h3>
              <p className="text-sm text-coral-400 font-mono whitespace-pre-wrap break-words">
                {cohort.errorMessage}
              </p>
            </div>
          </div>
        </Card>
      )}

      {/* Tabs */}
      <Tabs value={activeTab} onValueChange={setActiveTab}>
        <TabsList>
          <TabsTrigger value="overview">
            <Info className="w-4 h-4 mr-2" />
            Overview
          </TabsTrigger>
          <TabsTrigger value="rules">
            <Settings className="w-4 h-4 mr-2" />
            Rules
          </TabsTrigger>
        </TabsList>

        <TabsContent value="overview">
      {/* Metadata */}
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4 mb-6">
            <Card padding="sm">
              <div className="flex items-center gap-3">
          <div className="p-2 rounded-lg bg-carbon-800">
            <Calendar className="w-5 h-5 text-carbon-400" />
          </div>
          <div>
                  <p className="text-xs text-carbon-500 mb-1">Created</p>
                  <p className="text-sm text-carbon-200 font-medium">
              {format(new Date(cohort.createdAt), 'MMM d, yyyy HH:mm')}
            </p>
          </div>
        </div>
            </Card>

            <Card padding="sm">
              <div className="flex items-center gap-3">
          <div className="p-2 rounded-lg bg-carbon-800">
            <User className="w-5 h-5 text-carbon-400" />
          </div>
          <div>
                  <p className="text-xs text-carbon-500 mb-1">Created By</p>
                  <p className="text-sm text-carbon-200 font-medium">{cohort.createdBy}</p>
          </div>
        </div>
            </Card>

            <Card padding="sm">
              <div className="flex items-center gap-3">
          <div className="p-2 rounded-lg bg-carbon-800">
            <Clock className="w-5 h-5 text-carbon-400" />
          </div>
          <div>
                  <p className="text-xs text-carbon-500 mb-1">Membership TTL</p>
                  <p className="text-sm text-carbon-200 font-medium">
              {cohort.ttlSeconds 
                ? cohort.ttlSeconds >= 3600 
                  ? `${Math.floor(cohort.ttlSeconds / 3600)} hours`
                  : `${Math.floor(cohort.ttlSeconds / 60)} minutes`
                : 'Permanent'}
            </p>
          </div>
        </div>
            </Card>

            <Card padding="sm">
              <div className="flex items-center gap-3">
          <div className="p-2 rounded-lg bg-carbon-800">
            <Layers className="w-5 h-5 text-carbon-400" />
          </div>
          <div>
                  <p className="text-xs text-carbon-500 mb-1">Event Groups</p>
                  <p className="text-sm text-carbon-200 font-medium">{cohort.rule.groups.length}</p>
          </div>
        </div>
            </Card>
          </div>
        </TabsContent>

        <TabsContent value="rules">
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <RuleVisual rule={cohort.rule} />
        <RuleViewer rule={cohort.rule} />
      </div>
        </TabsContent>
      </Tabs>
    </div>
  );
}
