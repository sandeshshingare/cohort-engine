import { ReactNode } from 'react';
import clsx from 'clsx';

type BadgeVariant = 'default' | 'success' | 'warning' | 'error' | 'info';
type BadgeSize = 'sm' | 'md';

interface BadgeProps {
  children: ReactNode;
  variant?: BadgeVariant;
  size?: BadgeSize;
  className?: string;
  dot?: boolean;
}

export default function Badge({ children, variant = 'default', size = 'md', className, dot = false }: BadgeProps) {
  const variants = {
    default: 'bg-carbon-700 text-carbon-300',
    success: 'bg-mint-500/20 text-mint-400 border border-mint-500/30',
    warning: 'bg-amber-500/20 text-amber-400 border border-amber-500/30',
    error: 'bg-coral-500/20 text-coral-400 border border-coral-500/30',
    info: 'bg-electric-500/20 text-electric-400 border border-electric-500/30',
  };
  
  const sizes = {
    sm: 'px-2 py-0.5 text-xs',
    md: 'px-2.5 py-1 text-xs',
  };
  
  return (
    <span className={clsx(
      'inline-flex items-center gap-1.5 rounded-lg font-medium',
      variants[variant],
      sizes[size],
      className
    )}>
      {dot && <span className="w-1.5 h-1.5 rounded-full bg-current" />}
      {children}
    </span>
  );
}

