import { ReactNode } from 'react';
import clsx from 'clsx';

interface EmptyStateProps {
  icon?: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
  className?: string;
}

export default function EmptyState({ icon, title, description, action, className }: EmptyStateProps) {
  return (
    <div className={clsx('flex flex-col items-center justify-center py-16 px-6', className)}>
      {icon && (
        <div className="mb-6 p-6 rounded-2xl bg-carbon-850/60 border border-carbon-800/40 text-carbon-500 shadow-lg">
          {icon}
        </div>
      )}
      <h3 className="text-xl font-bold text-carbon-200 mb-3 tracking-tight">{title}</h3>
      {description && (
        <p className="text-sm text-carbon-500 text-center max-w-lg mb-6 leading-relaxed">{description}</p>
      )}
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}

