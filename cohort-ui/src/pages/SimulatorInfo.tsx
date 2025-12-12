import { useState, useEffect } from 'react';
import { 
  Activity, 
  Play, 
  Pause, 
  RefreshCw,
  Zap,
  Info,
  AlertCircle,
  TrendingUp,
  DollarSign,
  Gamepad2,
  Gift,
  UserPlus,
  Settings
} from 'lucide-react';
import { simulatorApi, ApiError } from '../api/client';
import { eventsApi, EventInfo } from '../api/events';
import { useToast } from '../components/Toast';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Badge from '../components/ui/Badge';
import Input from '../components/ui/Input';
import Skeleton from '../components/ui/Skeleton';
import clsx from 'clsx';

interface SimulatorStatus {
  running: boolean;
  eventsPerSecond: number;
  totalPublished: number;
}

interface EventDistribution {
  eventType: string;
  displayName: string;
  percentage: number;
  eventsPerSecond: number;
  icon: React.ReactNode;
  color: string;
}

export default function SimulatorInfo() {
  const [status, setStatus] = useState<SimulatorStatus | null>(null);
  const [events, setEvents] = useState<EventInfo[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionLoading, setActionLoading] = useState(false);
  const [eventsPerSecond, setEventsPerSecond] = useState(10);
  const [lastUpdate, setLastUpdate] = useState<Date | null>(null);
  const toast = useToast();

  // Event distribution based on simulator code (50% bill_payment, 20% game_event, 20% reward_redemption, 10% referral_completed)
  const eventDistributions: EventDistribution[] = [
    {
      eventType: 'bill_payment',
      displayName: 'Bill Payment',
      percentage: 50,
      eventsPerSecond: 0,
      icon: <DollarSign className="w-5 h-5" />,
      color: 'electric'
    },
    {
      eventType: 'game_event',
      displayName: 'Game Event',
      percentage: 20,
      eventsPerSecond: 0,
      icon: <Gamepad2 className="w-5 h-5" />,
      color: 'mint'
    },
    {
      eventType: 'reward_redemption',
      displayName: 'Reward Redemption',
      percentage: 20,
      eventsPerSecond: 0,
      icon: <Gift className="w-5 h-5" />,
      color: 'amber'
    },
    {
      eventType: 'referral_completed',
      displayName: 'Referral Completed',
      percentage: 10,
      eventsPerSecond: 0,
      icon: <UserPlus className="w-5 h-5" />,
      color: 'coral'
    }
  ];

  const fetchStatus = async () => {
    try {
      const data = await simulatorApi.getStatus();
      setStatus(data);
      setEventsPerSecond(data.eventsPerSecond);
      setLastUpdate(new Date());
      setError(null);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Failed to fetch simulator status');
      }
      console.error(err);
    }
  };

  const fetchEvents = async () => {
    try {
      const data = await eventsApi.list();
      setEvents(data);
    } catch (err) {
      console.error('Failed to fetch events:', err);
    }
  };

  useEffect(() => {
    const loadData = async () => {
      setLoading(true);
      await Promise.all([fetchStatus(), fetchEvents()]);
      setLoading(false);
    };
    loadData();

    // Poll status every 2 seconds if simulator is running
    const interval = setInterval(() => {
      if (status?.running) {
        fetchStatus();
      }
    }, 2000);

    return () => clearInterval(interval);
  }, []);

  const handleStart = async () => {
    setActionLoading(true);
    try {
      await simulatorApi.start(eventsPerSecond);
      await fetchStatus();
      toast.success(`Simulator started at ${eventsPerSecond} events/second`);
    } catch (err) {
      if (err instanceof ApiError) {
        toast.error(err.message);
      } else {
        toast.error('Failed to start simulator');
      }
    } finally {
      setActionLoading(false);
    }
  };

  const handleStop = async () => {
    setActionLoading(true);
    try {
      await simulatorApi.stop();
      await fetchStatus();
      toast.success('Simulator stopped');
    } catch (err) {
      if (err instanceof ApiError) {
        toast.error(err.message);
      } else {
        toast.error('Failed to stop simulator');
      }
    } finally {
      setActionLoading(false);
    }
  };

  const handleConfigure = async () => {
    setActionLoading(true);
    try {
      await simulatorApi.configure(eventsPerSecond);
      await fetchStatus();
      toast.success(`Simulator configured to ${eventsPerSecond} events/second`);
    } catch (err) {
      if (err instanceof ApiError) {
        toast.error(err.message);
      } else {
        toast.error('Failed to configure simulator');
      }
    } finally {
      setActionLoading(false);
    }
  };

  const getEventInfo = (eventType: string): EventInfo | undefined => {
    return events.find(e => e.name === eventType);
  };

  const getFieldValueRange = (eventType: string, fieldName: string): string => {
    // Based on EventGenerator code
    const ranges: Record<string, Record<string, string>> = {
      bill_payment: {
        amount: '100 - 100,000 (power users: 10,000 - 100,000)',
        status: 'success (95%), failed (5%)',
        biller_id: 'biller_0 - biller_99',
        category: 'electricity, mobile, broadband, water, gas, credit_card',
        paymentMethod: 'upi, card, netbanking, wallet'
      },
      game_event: {
        game_type: 'jackpot_spin, scratch_card',
        game_id: 'game_* (random UUID)',
        result: 'win (30%), lose (70%)',
        coins_won: '10 - 1,000 (if win)',
        jackpot_id: 'daily_spin, mega_jackpot, diwali_2024, weekly_bonus (if jackpot_spin)'
      },
      reward_redemption: {
        reward_type: 'voucher, cashback, coins, subscription',
        reward_id: 'random',
        points_used: '100 - 1,000 (multiples of 100)',
        value: 'points_used / 10'
      },
      referral_completed: {
        referral_code: 'random',
        referred_user_id: 'user_new_* (random UUID)',
        reward_amount: '500 (if completed, 80% rate)',
        status: 'completed (80%), pending (20%)'
      }
    };
    return ranges[eventType]?.[fieldName] || 'varies';
  };

  if (loading) {
    return (
      <div className="space-y-6 animate-fade-in">
        <div className="mb-2">
          <Skeleton className="h-10 w-64 mb-2" />
          <Skeleton className="h-6 w-96" />
        </div>
        <Card>
          <Skeleton className="h-64" />
        </Card>
      </div>
    );
  }

  return (
    <div className="space-y-8 animate-fade-in">
      {/* Header */}
      <div className="flex-1">
        <div className="flex items-center gap-3 mb-3">
          <div className="p-3 rounded-xl bg-gradient-to-br from-electric-500/20 to-mint-500/20 shadow-lg shadow-electric-500/10">
            <Activity className="w-7 h-7 text-electric-400" strokeWidth={2} />
          </div>
          <h1 className="text-4xl font-bold text-carbon-50 tracking-tight">Event Simulator</h1>
        </div>
        <p className="text-carbon-400 text-base leading-relaxed max-w-2xl">
          Control the event generator, monitor real-time metrics, and view event schemas for cohort rule configuration
        </p>
      </div>

      {/* Error State */}
      {error && (
        <Card className="border-coral-500/50 bg-coral-500/10">
          <div className="flex items-start gap-3">
            <AlertCircle className="w-5 h-5 text-coral-400 shrink-0 mt-0.5" />
            <div className="flex-1">
              <p className="text-coral-300 font-medium">Connection Error</p>
              <p className="text-coral-300/80 text-sm mt-1">{error}</p>
              <p className="text-coral-300/60 text-xs mt-2">Make sure the simulator service is running on port 8090</p>
            </div>
          </div>
        </Card>
      )}

      {/* Simulator Controls */}
      <Card>
        <div className="flex items-center justify-between mb-6">
          <div className="flex items-center gap-3">
            <div className="p-2 rounded-lg bg-electric-500/15">
              <Activity className="w-6 h-6 text-electric-400" />
            </div>
            <div>
              <h2 className="text-xl font-bold text-carbon-100">Simulator Status</h2>
              {lastUpdate && (
                <p className="text-xs text-carbon-500 mt-1">
                  Last updated: {lastUpdate.toLocaleTimeString()}
                </p>
              )}
            </div>
          </div>
          <Button
            variant="ghost"
            onClick={fetchStatus}
            disabled={actionLoading}
            leftIcon={<RefreshCw className={clsx('w-4 h-4', actionLoading && 'animate-spin')} />}
            aria-label="Refresh status"
          >
            Refresh
          </Button>
        </div>

        {status && (
          <div className="space-y-4">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              <div className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/50">
                <div className="flex items-center gap-3 mb-2">
                  <div className={clsx(
                    'w-3 h-3 rounded-full',
                    status.running ? 'bg-mint-400 animate-pulse' : 'bg-carbon-500'
                  )} />
                  <span className="text-sm text-carbon-400">Status</span>
                </div>
                <p className={clsx(
                  'text-2xl font-bold',
                  status.running ? 'text-mint-400' : 'text-carbon-500'
                )}>
                  {status.running ? 'Running' : 'Stopped'}
                </p>
              </div>

              <div className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/50">
                <div className="flex items-center gap-3 mb-2">
                  <Zap className="w-4 h-4 text-carbon-500" />
                  <span className="text-sm text-carbon-400">Events/Second</span>
                </div>
                <p className="text-2xl font-bold text-electric-400">{status.eventsPerSecond}</p>
              </div>

              <div className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/50">
                <div className="flex items-center gap-3 mb-2">
                  <TrendingUp className="w-4 h-4 text-carbon-500" />
                  <span className="text-sm text-carbon-400">Total Published</span>
                </div>
                <p className="text-2xl font-bold text-mint-400">
                  {status.totalPublished.toLocaleString()}
                </p>
              </div>
            </div>

            <div className="flex items-center gap-4 pt-4 border-t border-carbon-800/60">
              <div className="flex-1">
                <Input
                  label="Events Per Second"
                  type="number"
                  value={eventsPerSecond}
                  onChange={(e) => setEventsPerSecond(parseInt(e.target.value) || 0)}
                  min={1}
                  max={1000}
                  className="w-48"
                />
              </div>
              <div className="flex items-center gap-2">
                {status.running ? (
                  <>
                    <Button
                      variant="warning"
                      onClick={handleStop}
                      disabled={actionLoading}
                      leftIcon={<Pause className="w-4 h-4" />}
                    >
                      Stop
                    </Button>
                    <Button
                      variant="secondary"
                      onClick={handleConfigure}
                      disabled={actionLoading || eventsPerSecond === status.eventsPerSecond}
                      leftIcon={<Settings className="w-4 h-4" />}
                    >
                      Update Rate
                    </Button>
                  </>
                ) : (
                  <Button
                    variant="primary"
                    onClick={handleStart}
                    disabled={actionLoading || eventsPerSecond < 1}
                    leftIcon={<Play className="w-4 h-4" />}
                  >
                    Start Simulator
                  </Button>
                )}
              </div>
            </div>
          </div>
        )}
      </Card>

      {/* Event Distribution */}
      {status && (
        <Card>
          <h2 className="text-xl font-bold text-carbon-100 mb-6 flex items-center gap-3">
            <div className="p-2 rounded-lg bg-mint-500/15">
              <TrendingUp className="w-6 h-6 text-mint-400" />
            </div>
            Event Distribution
          </h2>

          <div className="space-y-3">
            {eventDistributions.map((dist) => {
              const currentEps = status.running 
                ? Math.round((dist.percentage / 100) * status.eventsPerSecond * 100) / 100
                : 0;
              
              return (
                <div
                  key={dist.eventType}
                  className="p-4 bg-carbon-800/50 rounded-xl border border-carbon-700/50"
                >
                  <div className="flex items-center justify-between mb-3">
                    <div className="flex items-center gap-3">
                      <div className={clsx(
                        'p-2 rounded-lg',
                        dist.color === 'electric' && 'bg-electric-500/15',
                        dist.color === 'mint' && 'bg-mint-500/15',
                        dist.color === 'amber' && 'bg-amber-500/15',
                        dist.color === 'coral' && 'bg-coral-500/15'
                      )}>
                        <div className={clsx(
                          'w-5 h-5',
                          dist.color === 'electric' && 'text-electric-400',
                          dist.color === 'mint' && 'text-mint-400',
                          dist.color === 'amber' && 'text-amber-400',
                          dist.color === 'coral' && 'text-coral-400'
                        )}>
                          {dist.icon}
                        </div>
                      </div>
                      <div>
                        <p className="font-semibold text-carbon-100">{dist.displayName}</p>
                        <p className="text-xs text-carbon-500 font-mono">{dist.eventType}</p>
                      </div>
                    </div>
                    <div className="flex items-center gap-4">
                      <div className="text-right">
                        <p className="text-sm text-carbon-400">Distribution</p>
                        <p className="text-lg font-bold text-carbon-100">{dist.percentage}%</p>
                      </div>
                      {status.running && (
                        <div className="text-right">
                          <p className="text-sm text-carbon-400">Current Rate</p>
                          <p className="text-lg font-bold text-mint-400">{currentEps}/s</p>
                        </div>
                      )}
                    </div>
                  </div>
                  <div className="w-full bg-carbon-900/50 rounded-full h-2 overflow-hidden">
                    <div
                      className={clsx(
                        'h-full transition-all duration-300',
                        dist.color === 'electric' && 'bg-gradient-to-r from-electric-500 to-electric-400',
                        dist.color === 'mint' && 'bg-gradient-to-r from-mint-500 to-mint-400',
                        dist.color === 'amber' && 'bg-gradient-to-r from-amber-500 to-amber-400',
                        dist.color === 'coral' && 'bg-gradient-to-r from-coral-500 to-coral-400'
                      )}
                      style={{ width: `${dist.percentage}%` }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        </Card>
      )}

      {/* Event Schemas & Sample Values */}
      <Card>
        <h2 className="text-xl font-bold text-carbon-100 mb-6 flex items-center gap-3">
          <div className="p-2 rounded-lg bg-electric-500/15">
            <Info className="w-6 h-6 text-electric-400" />
          </div>
          Event Schemas & Sample Values
        </h2>

        <div className="space-y-6">
          {eventDistributions.map((dist) => {
            const eventInfo = getEventInfo(dist.eventType);
            if (!eventInfo) return null;

            return (
              <div
                key={dist.eventType}
                className="p-6 bg-carbon-800/30 rounded-xl border border-carbon-700/50"
              >
                <div className="flex items-center gap-3 mb-4">
                  <div className={clsx(
                    'p-2 rounded-lg',
                    dist.color === 'electric' && 'bg-electric-500/15',
                    dist.color === 'mint' && 'bg-mint-500/15',
                    dist.color === 'amber' && 'bg-amber-500/15',
                    dist.color === 'coral' && 'bg-coral-500/15'
                  )}>
                    <div className={clsx(
                      'w-5 h-5',
                      dist.color === 'electric' && 'text-electric-400',
                      dist.color === 'mint' && 'text-mint-400',
                      dist.color === 'amber' && 'text-amber-400',
                      dist.color === 'coral' && 'text-coral-400'
                    )}>
                      {dist.icon}
                    </div>
                  </div>
                  <div>
                    <h3 className="text-lg font-semibold text-carbon-100">{dist.displayName}</h3>
                    <p className="text-xs text-carbon-500 font-mono">{dist.eventType}</p>
                  </div>
                  <Badge variant="info" className="ml-auto">
                    {dist.percentage}% distribution
                  </Badge>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  {eventInfo.fields.map((field) => {
                    const valueRange = getFieldValueRange(dist.eventType, field.name);
                    return (
                      <div
                        key={field.name}
                        className="p-3 bg-carbon-900/50 rounded-lg border border-carbon-700/30"
                      >
                        <div className="flex items-start justify-between mb-1">
                          <div className="flex items-center gap-2">
                            <span className="font-mono text-sm font-semibold text-carbon-100">
                              {field.name}
                            </span>
                            <Badge variant="default" className="text-xs">
                              {field.type}
                            </Badge>
                          </div>
                        </div>
                        <p className="text-xs text-carbon-500 mb-2">{field.description}</p>
                        <div className="mt-2 pt-2 border-t border-carbon-800/50">
                          <p className="text-xs text-carbon-400 mb-1">Sample Values:</p>
                          <p className="text-xs font-mono text-mint-400 break-words">
                            {valueRange}
                          </p>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })}
        </div>
      </Card>

      {/* Help Card */}
      <Card className="border-electric-500/30 bg-electric-500/5">
        <div className="flex items-start gap-3">
          <Info className="w-5 h-5 text-electric-400 shrink-0 mt-0.5" />
          <div>
            <h3 className="text-sm font-semibold text-electric-300 mb-2">Using This Information</h3>
            <ul className="text-sm text-carbon-300 space-y-1 list-disc list-inside">
              <li>Use the distribution percentages to understand event frequency</li>
              <li>Reference sample values when configuring filter conditions in cohort rules</li>
              <li>Field types (INT, DECIMAL, STRING) determine which aggregation functions are available</li>
              <li>Start the simulator to generate test events for your cohorts</li>
            </ul>
          </div>
        </div>
      </Card>
    </div>
  );
}

