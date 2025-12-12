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
  Sparkles,
  LayoutDashboard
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
    electric: 'from-electric-500/20 via-electric-600/10 to-electric-700/5 border-electric-500/40',
    mint: 'from-mint-500/20 via-mint-600/10 to-mint-700/5 border-mint-500/40',
    coral: 'from-coral-500/20 via-coral-600/10 to-coral-700/5 border-coral-500/40',
    amber: 'from-amber-500/20 via-amber-600/10 to-amber-700/5 border-amber-500/40',
  };

  const iconColors = {
    electric: 'text-electric-400',
    mint: 'text-mint-400',
    coral: 'text-coral-400',
    amber: 'text-amber-400',
  };

  const iconBgColors = {
    electric: 'bg-gradient-to-br from-electric-500/20 to-electric-600/10',
    mint: 'bg-gradient-to-br from-mint-500/20 to-mint-600/10',
    coral: 'bg-gradient-to-br from-coral-500/20 to-coral-600/10',
    amber: 'bg-gradient-to-br from-amber-500/20 to-amber-600/10',
  };
  
  const shadowColors = {
    electric: 'shadow-electric-500/10',
    mint: 'shadow-mint-500/10',
    coral: 'shadow-coral-500/10',
    amber: 'shadow-amber-500/10',
  };

  return (
    <Card className={clsx('bg-gradient-to-br border', colorClasses[color], shadowColors[color])} hover padding="sm">
      <div className="flex items-start justify-between gap-4">
        <div className="flex-1 min-w-0">
          <p className="text-xs font-bold text-carbon-500 mb-3 uppercase tracking-wider">{label}</p>
          {loading ? (
            <Skeleton className="h-10 w-24 mb-2" />
          ) : (
            <p className="text-4xl font-bold text-carbon-50 mb-2 tracking-tight">{value}</p>
          )}
          {trend && !loading && (
            <p className="text-sm text-mint-400 mt-2 flex items-center gap-1.5 font-semibold">
              <TrendingUp className="w-4 h-4" strokeWidth={2.5} />
              {trend}
            </p>
          )}
        </div>
        <div className={clsx('p-3.5 rounded-xl shrink-0 shadow-lg', iconBgColors[color], iconColors[color])}>
          <div className="w-7 h-7">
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
      <div className="flex items-start justify-between gap-6">
        <div className="flex-1">
          <div className="flex items-center gap-3 mb-3">
            <div className="p-3 rounded-xl bg-gradient-to-br from-electric-500/20 to-mint-500/20 shadow-lg shadow-electric-500/10">
              <LayoutDashboard className="w-7 h-7 text-electric-400" strokeWidth={2} />
            </div>
            <h1 className="text-4xl font-bold text-carbon-50 tracking-tight">Dashboard</h1>
          </div>
          <p className="text-carbon-400 text-base leading-relaxed max-w-2xl">
            Real-time analytics and insights for your user segmentation cohorts. Monitor performance, track active segments, and analyze behavioral patterns.
          </p>
        </div>
        <div className="flex items-center gap-3 shrink-0">
          <Button
            variant="secondary"
            onClick={handleRefresh}
            disabled={refreshing}
            leftIcon={<RefreshCw className={clsx('w-4 h-4', refreshing && 'animate-spin')} />}
          >
            Refresh
          </Button>
          <Link to="/cohorts/new">
            <Button
              variant="primary"
              size="md"
              leftIcon={<Zap className="w-5 h-5" />}
            >
            Create Cohort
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
      <Card padding="none">
        <div className="p-7 pb-5 border-b border-carbon-850/60">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-3">
              <div className="p-2.5 rounded-xl bg-gradient-to-br from-electric-500/20 to-electric-600/10 shadow-sm">
                <BarChart3 className="w-6 h-6 text-electric-400" strokeWidth={2} />
              </div>
              <div>
                <h2 className="text-2xl font-bold text-carbon-50 tracking-tight">Recent Cohorts</h2>
                <p className="text-sm text-carbon-500 mt-0.5">Latest user segments and their status</p>
              </div>
            </div>
            <Link 
              to="/cohorts" 
              className="text-sm font-semibold text-electric-400 hover:text-electric-300 flex items-center gap-2 transition-all group px-4 py-2 rounded-lg hover:bg-electric-500/10"
            >
              View all <ArrowRight className="w-4 h-4 group-hover:translate-x-1 transition-transform" />
            </Link>
          </div>
        </div>
        
        {loading ? (
          <div className="p-7 space-y-4">
            {[1, 2, 3].map(i => (
              <div key={i} className="flex items-center gap-4">
                <Skeleton variant="circular" width={56} height={56} />
                <div className="flex-1 space-y-2">
                  <Skeleton className="h-5 w-48" />
                  <Skeleton className="h-4 w-64" />
                </div>
                <Skeleton className="h-6 w-20" />
              </div>
            ))}
          </div>
        ) : recentCohorts.length === 0 ? (
          <div className="p-12">
            <EmptyState
              icon={<Users className="w-12 h-12" />}
              title="No cohorts yet"
              description="Get started by creating your first cohort to segment users based on behavioral events."
              action={
                <Link to="/cohorts/new">
                  <Button variant="primary" leftIcon={<Zap className="w-5 h-5" />}>
                    Create Your First Cohort
                  </Button>
              </Link>
              }
            />
          </div>
        ) : (
          <div className="divide-y divide-carbon-850/60">
            {recentCohorts.map((cohort, index) => (
              <div
                key={cohort.id}
                className="group flex items-center justify-between p-7 hover:bg-carbon-850/40 transition-all duration-200 animate-slide-up"
                style={{ animationDelay: `${index * 50}ms` }}
              >
                <Link
                  to={`/cohorts/${cohort.id}`}
                  className="flex-1 flex items-center gap-4 min-w-0"
                >
                  <div className="w-14 h-14 rounded-xl bg-gradient-to-br from-electric-500/25 to-mint-500/25 flex items-center justify-center group-hover:from-electric-500/35 group-hover:to-mint-500/35 transition-all duration-200 shadow-lg shadow-electric-500/10 shrink-0 border border-electric-500/20">
                    <Users className="w-7 h-7 text-electric-400" strokeWidth={2} />
                  </div>
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-3 mb-1.5">
                      <p className="font-bold text-lg text-carbon-100 group-hover:text-electric-400 transition-colors truncate">
                        {cohort.name}
                      </p>
                      <StatusBadge status={cohort.status} />
                    </div>
                    <p className="text-sm text-carbon-400 truncate mb-2">
                      {cohort.description || 'No description'}
                    </p>
                    <p className="text-xs text-carbon-500 font-semibold">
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
          <div className="flex items-center gap-3 mb-7">
            <div className="p-3 rounded-xl bg-gradient-to-br from-electric-500/20 to-electric-600/10 shadow-sm">
              <Zap className="w-6 h-6 text-electric-400" strokeWidth={2} />
            </div>
            <h3 className="text-2xl font-bold text-carbon-50 tracking-tight">How It Works</h3>
          </div>
          <ul className="space-y-5">
            <li className="flex items-start gap-4">
              <span className="w-10 h-10 rounded-xl bg-gradient-to-br from-electric-500/25 to-electric-600/15 text-electric-300 flex items-center justify-center text-sm font-bold shrink-0 border border-electric-500/30 shadow-sm">1</span>
              <div className="flex-1">
                <p className="font-bold text-carbon-100 mb-1.5 text-base">Define Rules</p>
                <p className="text-sm text-carbon-400 leading-relaxed">Define behavioral rules using event-based conditions and complex logical operators</p>
              </div>
            </li>
            <li className="flex items-start gap-4">
              <span className="w-10 h-10 rounded-xl bg-gradient-to-br from-electric-500/25 to-electric-600/15 text-electric-300 flex items-center justify-center text-sm font-bold shrink-0 border border-electric-500/30 shadow-sm">2</span>
              <div className="flex-1">
                <p className="font-bold text-carbon-100 mb-1.5 text-base">Real-time Processing</p>
                <p className="text-sm text-carbon-400 leading-relaxed">Apache Flink jobs process events in real-time against your rules with millisecond precision</p>
              </div>
            </li>
            <li className="flex items-start gap-4">
              <span className="w-10 h-10 rounded-xl bg-gradient-to-br from-electric-500/25 to-electric-600/15 text-electric-300 flex items-center justify-center text-sm font-bold shrink-0 border border-electric-500/30 shadow-sm">3</span>
              <div className="flex-1">
                <p className="font-bold text-carbon-100 mb-1.5 text-base">Fast Queries</p>
                <p className="text-sm text-carbon-400 leading-relaxed">Query user cohort membership with sub-10ms latency via distributed cache</p>
              </div>
            </li>
          </ul>
        </Card>

        <Card>
          <div className="flex items-center gap-3 mb-7">
            <div className="p-3 rounded-xl bg-gradient-to-br from-mint-500/20 to-mint-600/10 shadow-sm">
              <Sparkles className="w-6 h-6 text-mint-400" strokeWidth={2} />
            </div>
            <h3 className="text-2xl font-bold text-carbon-50 tracking-tight">Platform Capabilities</h3>
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="p-5 glass-card rounded-xl border border-carbon-800/40 hover:border-mint-500/40 transition-all hover:scale-[1.02] shadow-sm">
              <p className="text-carbon-500 font-bold text-xs mb-3 uppercase tracking-wider">Event Throughput</p>
              <p className="text-4xl font-bold text-mint-400 tracking-tight">100K<span className="text-xl text-carbon-500">/sec</span></p>
            </div>
            <div className="p-5 glass-card rounded-xl border border-carbon-800/40 hover:border-electric-500/40 transition-all hover:scale-[1.02] shadow-sm">
              <p className="text-carbon-500 font-bold text-xs mb-3 uppercase tracking-wider">Query Latency</p>
              <p className="text-4xl font-bold text-electric-400 tracking-tight">&lt;10<span className="text-xl text-carbon-500">ms</span></p>
            </div>
            <div className="p-5 glass-card rounded-xl border border-carbon-800/40 hover:border-amber-500/40 transition-all hover:scale-[1.02] shadow-sm">
              <p className="text-carbon-500 font-bold text-xs mb-3 uppercase tracking-wider">Daily Users</p>
              <p className="text-4xl font-bold text-amber-400 tracking-tight">100<span className="text-xl text-carbon-500">M+</span></p>
            </div>
            <div className="p-5 glass-card rounded-xl border border-carbon-800/40 hover:border-violet-500/40 transition-all hover:scale-[1.02] shadow-sm">
              <p className="text-carbon-500 font-bold text-xs mb-3 uppercase tracking-wider">Uptime SLA</p>
              <p className="text-4xl font-bold text-violet-400 tracking-tight">99.9<span className="text-xl text-carbon-500">%</span></p>
            </div>
          </div>
        </Card>
      </div>
    </div>
  );
}
