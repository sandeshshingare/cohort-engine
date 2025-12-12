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
    sm: 'p-5',
    md: 'p-7',
    lg: 'p-9',
  };
  
  return (
    <div
      className={clsx(
        'glass-panel rounded-2xl border border-carbon-800/50 shadow-lg',
        paddingClasses[padding],
        hover && 'transition-all duration-300 hover:border-carbon-700/70 hover:shadow-2xl hover:-translate-y-1 cursor-pointer',
        className
      )}
    >
      {children}
    </div>
  );
}

