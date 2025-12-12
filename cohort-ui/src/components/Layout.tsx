import { ReactNode } from 'react';
import { NavLink, useLocation } from 'react-router-dom';
import { 
  LayoutDashboard, 
  Users, 
  PlusCircle, 
  Search,
  Activity,
  PlayCircle,
  Zap
} from 'lucide-react';
import clsx from 'clsx';
import TopBar from './TopBar';

interface LayoutProps {
  children: ReactNode;
}

const navItems = [
  { to: '/', icon: LayoutDashboard, label: 'Dashboard', description: 'Overview & analytics' },
  { to: '/cohorts', icon: Users, label: 'Cohorts', description: 'Manage cohorts' },
  { to: '/cohorts/new', icon: PlusCircle, label: 'Create Cohort', description: 'New segmentation' },
  { to: '/membership', icon: Search, label: 'Membership Query', description: 'Check membership' },
  { to: '/simulator', icon: PlayCircle, label: 'Event Simulator', description: 'Event info & config' },
];

export default function Layout({ children }: LayoutProps) {
  const location = useLocation();

  return (
    <div className="min-h-screen bg-carbon-950 flex">
      {/* Sidebar */}
      <aside className="w-72 bg-carbon-925/98 backdrop-blur-xl border-r border-carbon-850/80 flex flex-col shadow-2xl z-20">
        {/* Logo */}
        <div className="h-20 flex items-center gap-3 px-6 border-b border-carbon-850/80 bg-gradient-to-r from-carbon-925/80 to-carbon-900/50">
          <div className="w-11 h-11 rounded-xl bg-gradient-to-br from-electric-500 via-electric-600 to-mint-500 flex items-center justify-center shadow-lg shadow-electric-500/40 relative overflow-hidden group">
            <div className="absolute inset-0 bg-gradient-to-br from-white/20 to-transparent opacity-0 group-hover:opacity-100 transition-opacity"></div>
            <Zap className="w-6 h-6 text-white relative z-10" strokeWidth={2.5} />
          </div>
          <div className="flex-1 min-w-0">
            <h1 className="text-lg font-bold text-carbon-100 tracking-tight truncate">Cohort Engine</h1>
            <p className="text-xs text-carbon-500 font-medium tracking-wide">Real-time Segmentation</p>
          </div>
        </div>

        {/* Navigation */}
        <nav className="flex-1 p-5 space-y-2 overflow-y-auto">
          <div className="text-xs font-semibold text-carbon-600 uppercase tracking-wider px-4 mb-3">
            Navigation
          </div>
          {navItems.map(({ to, icon: Icon, label, description }) => {
            // More precise active state: exact match, or starts with path but handle /cohorts specially
            let isActive = false;
            if (location.pathname === to) {
              isActive = true;
            } else if (to === '/cohorts') {
              // Only active for /cohorts or /cohorts/:id, but not /cohorts/new
              isActive = location.pathname === '/cohorts' || 
                        (location.pathname.startsWith('/cohorts/') && !location.pathname.startsWith('/cohorts/new'));
            } else if (to !== '/' && location.pathname.startsWith(to)) {
              isActive = true;
            }
            
            return (
              <NavLink
                key={to}
                to={to}
                className={clsx(
                  'group flex items-start gap-3 px-4 py-3.5 rounded-xl transition-all duration-200 relative',
                  isActive 
                    ? 'bg-gradient-to-r from-electric-500/15 via-electric-500/10 to-transparent text-electric-300 shadow-lg shadow-electric-500/5' 
                    : 'text-carbon-400 hover:text-carbon-200 hover:bg-carbon-850/60'
                )}
              >
                {isActive && (
                  <div className="absolute left-0 top-1/2 -translate-y-1/2 w-1 h-8 bg-gradient-to-b from-electric-400 to-mint-400 rounded-r-full"></div>
                )}
                <div className={clsx(
                  'w-9 h-9 rounded-lg flex items-center justify-center transition-all duration-200 shrink-0',
                  isActive 
                    ? 'bg-electric-500/20 text-electric-400 shadow-sm shadow-electric-500/20' 
                    : 'bg-carbon-850/60 text-carbon-500 group-hover:bg-carbon-800 group-hover:text-carbon-300'
                )}>
                  <Icon className="w-5 h-5" strokeWidth={2} />
                </div>
                <div className="flex-1 min-w-0">
                  <div className={clsx(
                    'font-semibold text-sm mb-0.5 truncate',
                    isActive && 'text-carbon-100'
                  )}>{label}</div>
                  <div className={clsx(
                    'text-xs transition-colors truncate',
                    isActive ? 'text-electric-400/60' : 'text-carbon-600 group-hover:text-carbon-500'
                  )}>
                    {description}
                  </div>
                </div>
              </NavLink>
            );
          })}
        </nav>

        {/* Status footer */}
        <div className="p-5 border-t border-carbon-850/80 bg-carbon-900/20">
          <div className="glass-card p-4 rounded-xl">
            <div className="flex items-center gap-2.5 mb-3">
              <div className="w-8 h-8 rounded-lg bg-mint-500/15 flex items-center justify-center">
                <Activity className="w-4 h-4 text-mint-400 shrink-0" />
              </div>
              <span className="text-sm font-semibold text-carbon-200">System Health</span>
            </div>
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-xs text-carbon-500 font-medium">API</span>
                <div className="flex items-center gap-1.5">
                  <span className="w-1.5 h-1.5 rounded-full bg-mint-400 animate-pulse shadow-sm shadow-mint-400/50" />
                  <span className="text-xs text-mint-400 font-medium">Healthy</span>
                </div>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-xs text-carbon-500 font-medium">Flink</span>
                <div className="flex items-center gap-1.5">
                  <span className="w-1.5 h-1.5 rounded-full bg-mint-400 animate-pulse shadow-sm shadow-mint-400/50" />
                  <span className="text-xs text-mint-400 font-medium">Running</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </aside>

      {/* Main content */}
      <main className="flex-1 flex flex-col overflow-hidden bg-gradient-to-br from-carbon-950 via-carbon-950 to-carbon-925">
        <TopBar />
        <div className="flex-1 overflow-auto">
          <div className="p-8 max-w-[1920px] mx-auto">
            {children}
          </div>
        </div>
      </main>
    </div>
  );
}

