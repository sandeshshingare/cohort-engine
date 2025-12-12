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
    default: 'bg-carbon-800/60 text-carbon-300 border border-carbon-700/50',
    success: 'bg-mint-500/15 text-mint-300 border border-mint-500/30 shadow-sm shadow-mint-500/5',
    warning: 'bg-amber-500/15 text-amber-300 border border-amber-500/30 shadow-sm shadow-amber-500/5',
    error: 'bg-coral-500/15 text-coral-300 border border-coral-500/30 shadow-sm shadow-coral-500/5',
    info: 'bg-electric-500/15 text-electric-300 border border-electric-500/30 shadow-sm shadow-electric-500/5',
  };
  
  const sizes = {
    sm: 'px-2 py-1 text-xs',
    md: 'px-2.5 py-1.5 text-xs',
  };
  
  const dotColors = {
    default: 'bg-carbon-400',
    success: 'bg-mint-400',
    warning: 'bg-amber-400',
    error: 'bg-coral-400',
    info: 'bg-electric-400',
  };
  
  return (
    <span className={clsx(
      'inline-flex items-center gap-2 rounded-lg font-semibold tracking-wide',
      variants[variant],
      sizes[size],
      className
    )}>
      {dot && <span className={clsx('w-1.5 h-1.5 rounded-full animate-pulse', dotColors[variant])} />}
      {children}
    </span>
  );
}

