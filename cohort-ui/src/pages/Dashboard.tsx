import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { 
  Users, 
  Activity, 
  TrendingUp, 
  Clock,
  ArrowRight,
  Zap,
  RefreshCw,
  AlertCircle,
  Copy,
  ExternalLink,
  BarChart3,
  Sparkles
} from 'lucide-react';
import { cohortApi } from '../api/client';
import type { Cohort, CohortStatus } from '../types/cohort';
import { STATUS_CONFIG } from '../types/cohort';
import { useToast } from '../components/Toast';
import Card from '../components/ui/Card';
import Badge from '../components/ui/Badge';
import Button from '../components/ui/Button';
import EmptyState from '../components/ui/EmptyState';
import Skeleton from '../components/ui/Skeleton';
import clsx from 'clsx';
import { formatDistanceToNow } from 'date-fns';

interface StatCardProps {
  label: string;
  value: string | number;
  icon: React.ReactNode;
  trend?: string;
  color: 'electric' | 'mint' | 'coral' | 'amber';
  loading?: boolean;
}

function StatCard({ label, value, icon, trend, color, loading }: StatCardProps) {
  const colorClasses = {
    electric: 'from-electric-500/25 via-electric-500/10 to-electric-600/5 border-electric-500/40',
    mint: 'from-mint-500/25 via-mint-500/10 to-mint-600/5 border-mint-500/40',
    coral: 'from-coral-500/25 via-coral-500/10 to-coral-600/5 border-coral-500/40',
    amber: 'from-amber-500/25 via-amber-500/10 to-amber-600/5 border-amber-500/40',
  };

  const iconColors = {
    electric: 'text-electric-400',
    mint: 'text-mint-400',
    coral: 'text-coral-400',
    amber: 'text-amber-400',
  };

  const iconBgColors = {
    electric: 'bg-electric-500/15',
    mint: 'bg-mint-500/15',
    coral: 'bg-coral-500/15',
    amber: 'bg-amber-500/15',
  };

  return (
    <Card className={clsx('bg-gradient-to-br border', colorClasses[color])} hover>
      <div className="flex items-start justify-between">
        <div className="flex-1 min-w-0">
          <p className="text-xs font-semibold text-carbon-400 mb-3 uppercase tracking-wider">{label}</p>
          {loading ? (
            <Skeleton className="h-10 w-24 mb-2" />
          ) : (
            <p className="text-4xl font-bold text-carbon-100 mb-2">{value}</p>
          )}
          {trend && !loading && (
            <p className="text-sm text-mint-400 mt-2 flex items-center gap-1.5 font-medium">
              <TrendingUp className="w-4 h-4" />
              {trend}
            </p>
          )}
        </div>
        <div className={clsx('p-3 rounded-xl shrink-0', iconBgColors[color], iconColors[color])}>
          <div className="w-6 h-6">
            {icon}
          </div>
        </div>
      </div>
    </Card>
  );
}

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
      {config.label}
    </Badge>
  );
}

export default function Dashboard() {
  const [cohorts, setCohorts] = useState<Cohort[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const toast = useToast();

  const fetchCohorts = async (showToast = false) => {
    try {
      const data = await cohortApi.list();
      setCohorts(data);
      if (showToast) {
        toast.success('Dashboard updated');
      }
    } catch (error) {
      console.error(error);
      toast.error('Failed to load cohorts');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  };

  useEffect(() => {
    fetchCohorts();
  }, []);

  const handleRefresh = () => {
    setRefreshing(true);
    fetchCohorts(true);
  };

  const stats = {
    total: cohorts.length,
    running: cohorts.filter(c => c.status === 'RUNNING').length,
    paused: cohorts.filter(c => c.status === 'PAUSED').length,
    failed: cohorts.filter(c => c.status === 'FAILED').length,
    deploying: cohorts.filter(c => c.status === 'DEPLOYING').length,
  };

  const handleCopyCohortId = (id: string) => {
    navigator.clipboard.writeText(id);
    toast.success('Cohort ID copied to clipboard');
  };

  const recentCohorts = [...cohorts]
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
    .slice(0, 5);

  return (
    <div className="space-y-8 animate-fade-in">
      {/* Header */}
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-4xl font-bold text-carbon-100 mb-2">Dashboard</h1>
          <p className="text-carbon-400 text-lg">Real-time user segmentation overview</p>
        </div>
        <div className="flex items-center gap-3">
          <Button
            variant="ghost"
            onClick={handleRefresh}
            disabled={refreshing}
            leftIcon={<RefreshCw className={clsx('w-4 h-4', refreshing && 'animate-spin')} />}
          >
            Refresh
          </Button>
          <Link to="/cohorts/new">
            <Button
              variant="primary"
              leftIcon={<Zap className="w-4 h-4" />}
            >
            New Cohort
            </Button>
          </Link>
        </div>
      </div>

      {/* Stats Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-5 gap-4">
        <StatCard
          label="Total Cohorts"
          value={loading ? '—' : stats.total}
          icon={<Users className="w-6 h-6" />}
          color="electric"
          loading={loading}
        />
        <StatCard
          label="Active (Running)"
          value={loading ? '—' : stats.running}
          icon={<Activity className="w-6 h-6" />}
          color="mint"
          loading={loading}
        />
        <StatCard
          label="Deploying"
          value={loading ? '—' : stats.deploying}
          icon={<RefreshCw className="w-6 h-6" />}
          color="amber"
          loading={loading}
        />
        <StatCard
          label="Paused"
          value={loading ? '—' : stats.paused}
          icon={<Clock className="w-6 h-6" />}
          color="amber"
          loading={loading}
        />
        <StatCard
          label="Failed"
          value={loading ? '—' : stats.failed}
          icon={<AlertCircle className="w-6 h-6" />}
          color="coral"
          loading={loading}
        />
      </div>

      {/* Recent Cohorts */}
      <Card>
        <div className="flex items-center justify-between mb-6 pb-4 border-b border-carbon-800/60">
          <div className="flex items-center gap-3">
            <div className="p-2 rounded-lg bg-electric-500/15">
              <BarChart3 className="w-5 h-5 text-electric-400" />
            </div>
          <h2 className="text-2xl font-bold text-carbon-100">Recent Cohorts</h2>
          </div>
          <Link 
            to="/cohorts" 
            className="text-sm font-medium text-electric-400 hover:text-electric-300 flex items-center gap-2 transition-colors group"
          >
            View all <ArrowRight className="w-4 h-4 group-hover:translate-x-1 transition-transform" />
          </Link>
        </div>
        
        {loading ? (
          <div className="space-y-4">
            {[1, 2, 3].map(i => (
              <div key={i} className="flex items-center gap-4 p-4">
                <Skeleton variant="circular" width={48} height={48} />
                <div className="flex-1 space-y-2">
                  <Skeleton className="h-5 w-48" />
                  <Skeleton className="h-4 w-64" />
                </div>
                <Skeleton className="h-6 w-20" />
              </div>
            ))}
          </div>
        ) : recentCohorts.length === 0 ? (
          <EmptyState
            icon={<Users className="w-12 h-12" />}
            title="No cohorts yet"
            description="Get started by creating your first cohort to segment users based on behavioral events."
            action={
              <Link to="/cohorts/new">
                <Button variant="primary" leftIcon={<Zap className="w-4 h-4" />}>
                  Create Your First Cohort
                </Button>
            </Link>
            }
          />
        ) : (
          <div className="divide-y divide-carbon-800/60">
            {recentCohorts.map((cohort, index) => (
              <div
                key={cohort.id}
                className="group flex items-center justify-between p-6 hover:bg-carbon-800/40 transition-all duration-200 animate-slide-up border-l-4 border-transparent hover:border-electric-500/50"
                style={{ animationDelay: `${index * 50}ms` }}
              >
                <Link
                  to={`/cohorts/${cohort.id}`}
                  className="flex-1 flex items-center gap-4 min-w-0"
                >
                  <div className="w-12 h-12 rounded-xl bg-gradient-to-br from-electric-500/25 to-mint-500/25 flex items-center justify-center group-hover:from-electric-500/35 group-hover:to-mint-500/35 transition-all duration-200 shadow-lg shadow-electric-500/10 shrink-0">
                    <Users className="w-6 h-6 text-electric-400" />
                  </div>
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-3 mb-1">
                      <p className="font-semibold text-lg text-carbon-100 group-hover:text-electric-400 transition-colors truncate">
                        {cohort.name}
                      </p>
                      <StatusBadge status={cohort.status} />
                    </div>
                    <p className="text-sm text-carbon-400 truncate mb-2">
                      {cohort.description || 'No description'}
                    </p>
                    <p className="text-xs text-carbon-500 font-medium">
                      Created {formatDistanceToNow(new Date(cohort.createdAt), { addSuffix: true })}
                    </p>
                  </div>
                </Link>
                <div className="flex items-center gap-2 shrink-0">
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={(e) => {
                      e.stopPropagation();
                      handleCopyCohortId(cohort.id);
                    }}
                    className="opacity-0 group-hover:opacity-100 transition-opacity"
                    leftIcon={<Copy className="w-4 h-4" />}
                    aria-label="Copy cohort ID"
                  >
                    Copy
                  </Button>
                  <Link to={`/cohorts/${cohort.id}`}>
                    <Button
                      variant="ghost"
                      size="sm"
                      className="opacity-0 group-hover:opacity-100 transition-opacity"
                      leftIcon={<ExternalLink className="w-4 h-4" />}
                      aria-label="View cohort"
                    >
                      View
                    </Button>
                  </Link>
                </div>
              </div>
            ))}
          </div>
        )}
      </Card>

      {/* Quick Info Cards */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <Card>
          <h3 className="text-xl font-bold text-carbon-100 mb-6 flex items-center gap-3">
            <div className="p-2 rounded-lg bg-electric-500/15">
              <Zap className="w-6 h-6 text-electric-400" />
            </div>
            How It Works
          </h3>
          <ul className="space-y-4">
            <li className="flex items-start gap-4">
              <span className="w-8 h-8 rounded-xl bg-electric-500/20 text-electric-400 flex items-center justify-center text-sm font-bold shrink-0 border border-electric-500/30">1</span>
              <div>
                <p className="font-semibold text-carbon-100 mb-1">Define Rules</p>
                <p className="text-sm text-carbon-400 leading-relaxed">Define behavioral rules using event-based conditions</p>
              </div>
            </li>
            <li className="flex items-start gap-4">
              <span className="w-8 h-8 rounded-xl bg-electric-500/20 text-electric-400 flex items-center justify-center text-sm font-bold shrink-0 border border-electric-500/30">2</span>
              <div>
                <p className="font-semibold text-carbon-100 mb-1">Real-time Processing</p>
                <p className="text-sm text-carbon-400 leading-relaxed">Flink jobs process events in real-time against your rules</p>
              </div>
            </li>
            <li className="flex items-start gap-4">
              <span className="w-8 h-8 rounded-xl bg-electric-500/20 text-electric-400 flex items-center justify-center text-sm font-bold shrink-0 border border-electric-500/30">3</span>
              <div>
                <p className="font-semibold text-carbon-100 mb-1">Fast Queries</p>
                <p className="text-sm text-carbon-400 leading-relaxed">Query user cohort membership with sub-10ms latency</p>
              </div>
            </li>
          </ul>
        </Card>

        <Card>
          <h3 className="text-xl font-bold text-carbon-100 mb-6 flex items-center gap-3">
            <div className="p-2 rounded-lg bg-mint-500/15">
              <Sparkles className="w-6 h-6 text-mint-400" />
            </div>
            Platform Capabilities
          </h3>
          <div className="grid grid-cols-2 gap-4">
            <div className="p-4 bg-carbon-800/40 rounded-xl border border-carbon-700/30 hover:border-carbon-600/50 transition-colors">
              <p className="text-carbon-400 font-medium text-xs mb-2 uppercase tracking-wide">Event Throughput</p>
              <p className="text-3xl font-bold text-mint-400">100K/sec</p>
            </div>
            <div className="p-4 bg-carbon-800/40 rounded-xl border border-carbon-700/30 hover:border-carbon-600/50 transition-colors">
              <p className="text-carbon-400 font-medium text-xs mb-2 uppercase tracking-wide">Query Latency</p>
              <p className="text-3xl font-bold text-electric-400">&lt;10ms</p>
            </div>
            <div className="p-4 bg-carbon-800/40 rounded-xl border border-carbon-700/30 hover:border-carbon-600/50 transition-colors">
              <p className="text-carbon-400 font-medium text-xs mb-2 uppercase tracking-wide">Daily Users</p>
              <p className="text-3xl font-bold text-amber-400">100M</p>
            </div>
            <div className="p-4 bg-carbon-800/40 rounded-xl border border-carbon-700/30 hover:border-carbon-600/50 transition-colors">
              <p className="text-carbon-400 font-medium text-xs mb-2 uppercase tracking-wide">Uptime</p>
              <p className="text-3xl font-bold text-coral-400">99.9%</p>
            </div>
          </div>
        </Card>
      </div>
    </div>
  );
}
