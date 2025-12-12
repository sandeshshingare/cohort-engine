import { ReactNode } from 'react';
import clsx from 'clsx';

interface CardProps {
  children: ReactNode;
  className?: string;
  hover?: boolean;
  padding?: 'none' | 'sm' | 'md' | 'lg';
}

export default function Card({ children, className, hover = false, padding = 'md' }: CardProps) {
  const paddingClasses = {
    none: '',
    sm: 'p-4',
    md: 'p-6',
    lg: 'p-8',
  };
  
  return (
    <div
      className={clsx(
        'glass-panel rounded-xl border border-carbon-700/40',
        paddingClasses[padding],
        hover && 'transition-all duration-300 hover:border-carbon-600/60 hover:shadow-xl hover:-translate-y-0.5',
        className
      )}
    >
      {children}
    </div>
  );
}

