import { ReactNode } from 'react';
import { NavLink, useLocation } from 'react-router-dom';
import { 
  LayoutDashboard, 
  Users, 
  PlusCircle, 
  Search,
  Layers,
  Activity,
  PlayCircle
} from 'lucide-react';
import clsx from 'clsx';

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
      <aside className="w-80 bg-carbon-900/95 backdrop-blur-xl border-r border-carbon-800/60 flex flex-col shadow-2xl z-10">
        {/* Logo */}
        <div className="h-20 flex items-center gap-3 px-6 border-b border-carbon-800/60 bg-gradient-to-r from-carbon-900/50 to-carbon-900/30">
          <div className="w-10 h-10 rounded-xl bg-gradient-to-br from-electric-500 via-electric-500 to-mint-500 flex items-center justify-center shadow-lg shadow-electric-500/30">
            <Layers className="w-5 h-5 text-white" />
          </div>
          <div className="flex-1 min-w-0">
            <h1 className="text-lg font-bold text-carbon-100 tracking-tight truncate">Cohort Engine</h1>
            <p className="text-xs text-carbon-500 font-medium">Real-time Segmentation</p>
          </div>
        </div>

        {/* Navigation */}
        <nav className="flex-1 p-4 space-y-1.5 overflow-y-auto">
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
                  'group flex items-start gap-3 px-4 py-3 rounded-xl transition-all duration-200',
                  'border',
                  isActive 
                    ? 'bg-gradient-to-r from-electric-500/20 via-electric-500/15 to-mint-500/10 text-electric-300 border-electric-500/40 shadow-lg shadow-electric-500/10' 
                    : 'text-carbon-400 hover:text-carbon-200 hover:bg-carbon-800/40 hover:border-carbon-700/50 border-transparent'
                )}
              >
                <Icon className={clsx(
                  'w-5 h-5 mt-0.5 transition-all duration-200 shrink-0',
                  isActive ? 'text-electric-400 scale-110' : 'text-carbon-500 group-hover:text-carbon-300'
                )} />
                <div className="flex-1 min-w-0">
                  <div className="font-medium text-sm">{label}</div>
                  <div className={clsx(
                    'text-xs mt-0.5 transition-colors',
                    isActive ? 'text-electric-400/70' : 'text-carbon-600 group-hover:text-carbon-500'
                  )}>
                    {description}
                  </div>
                </div>
              </NavLink>
            );
          })}
        </nav>

        {/* Status footer */}
        <div className="p-4 border-t border-carbon-800/60 bg-carbon-900/30">
          <div className="glass-panel p-4 rounded-xl border border-carbon-700/40">
            <div className="flex items-center gap-2 mb-2">
              <Activity className="w-4 h-4 text-mint-400 shrink-0" />
              <span className="text-sm font-semibold text-carbon-300">System Status</span>
            </div>
            <div className="flex items-center gap-2">
              <span className="w-2 h-2 rounded-full bg-mint-400 animate-pulse shadow-sm shadow-mint-400/50" />
              <span className="text-xs text-carbon-400 font-medium">All services operational</span>
            </div>
          </div>
        </div>
      </aside>

      {/* Main content */}
      <main className="flex-1 overflow-auto bg-gradient-to-br from-carbon-950 via-carbon-950 to-carbon-900/30">
        <div className="p-8 max-w-[1920px] mx-auto">
          {children}
        </div>
      </main>
    </div>
  );
}

