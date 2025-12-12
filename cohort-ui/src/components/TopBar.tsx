import { useLocation, Link } from 'react-router-dom';
import { ChevronRight } from 'lucide-react';

interface BreadcrumbItem {
  label: string;
  to?: string;
}

function getBreadcrumbs(pathname: string): BreadcrumbItem[] {
  const segments = pathname.split('/').filter(Boolean);
  
  const breadcrumbs: BreadcrumbItem[] = [
    { label: 'Dashboard', to: '/' }
  ];
  
  if (segments.length === 0) {
    return breadcrumbs;
  }
  
  if (segments[0] === 'cohorts') {
    if (segments.length === 1) {
      breadcrumbs.push({ label: 'Cohorts' });
    } else if (segments[1] === 'new') {
      breadcrumbs.push(
        { label: 'Cohorts', to: '/cohorts' },
        { label: 'Create New' }
      );
    } else {
      breadcrumbs.push(
        { label: 'Cohorts', to: '/cohorts' },
        { label: `${segments[1].substring(0, 8)}...` }
      );
    }
  } else if (segments[0] === 'membership') {
    breadcrumbs.push({ label: 'Membership Query' });
  } else if (segments[0] === 'simulator') {
    breadcrumbs.push({ label: 'Event Simulator' });
  }
  
  return breadcrumbs;
}

export default function TopBar() {
  const location = useLocation();
  const breadcrumbs = getBreadcrumbs(location.pathname);

  return (
    <div className="h-16 glass-panel border-b border-carbon-800/60 flex items-center px-8 sticky top-0 z-50">
      <nav className="flex items-center gap-2 min-w-0 flex-1" aria-label="Breadcrumb">
        {breadcrumbs.map((crumb, index) => (
          <div key={index} className="flex items-center gap-2 min-w-0">
            {index > 0 && (
              <ChevronRight className="w-4 h-4 text-carbon-600 shrink-0" />
            )}
            {crumb.to ? (
              <Link
                to={crumb.to}
                className="text-sm font-semibold text-carbon-400 hover:text-electric-400 transition-colors truncate"
              >
                {crumb.label}
              </Link>
            ) : (
              <span className="text-sm font-bold text-carbon-100 truncate">
                {crumb.label}
              </span>
            )}
          </div>
        ))}
      </nav>
    </div>
  );
}

