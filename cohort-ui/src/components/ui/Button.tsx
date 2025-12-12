import { ButtonHTMLAttributes, ReactNode } from 'react';
import clsx from 'clsx';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'danger' | 'ghost' | 'outline' | 'success' | 'warning';
  size?: 'sm' | 'md' | 'lg';
  isLoading?: boolean;
  leftIcon?: ReactNode;
  rightIcon?: ReactNode;
  children: ReactNode;
}

export default function Button({
  variant = 'primary',
  size = 'md',
  isLoading = false,
  leftIcon,
  rightIcon,
  className,
  disabled,
  children,
  ...props
}: ButtonProps) {
  const baseStyles = 'inline-flex items-center justify-center font-medium rounded-lg transition-all duration-200 focus:outline-none focus:ring-2 focus:ring-offset-2 focus:ring-offset-carbon-950 disabled:opacity-50 disabled:cursor-not-allowed';
  
  const variants = {
    primary: 'bg-gradient-to-r from-electric-500 to-mint-500 text-white hover:opacity-90 active:scale-[0.98] shadow-lg shadow-electric-500/25 focus:ring-electric-500/50',
    secondary: 'bg-carbon-800/80 text-carbon-200 border border-carbon-700/50 hover:bg-carbon-700/80 hover:border-carbon-600/50 focus:ring-carbon-600/50',
    danger: 'bg-coral-500/20 text-coral-400 border border-coral-500/40 hover:bg-coral-500/30 focus:ring-coral-500/50',
    success: 'bg-mint-500/20 text-mint-400 border border-mint-500/40 hover:bg-mint-500/30 focus:ring-mint-500/50',
    warning: 'bg-amber-500/20 text-amber-400 border border-amber-500/40 hover:bg-amber-500/30 focus:ring-amber-500/50',
    ghost: 'text-carbon-400 hover:text-carbon-200 hover:bg-carbon-800/60 focus:ring-carbon-600/50',
    outline: 'bg-transparent text-carbon-300 border border-carbon-700 hover:bg-carbon-800/60 hover:border-carbon-600 focus:ring-carbon-600/50',
  };
  
  const sizes = {
    sm: 'px-3 py-1.5 text-sm gap-1.5',
    md: 'px-4 py-2.5 text-sm gap-2',
    lg: 'px-6 py-3 text-base gap-2',
  };
  
  return (
    <button
      className={clsx(baseStyles, variants[variant], sizes[size], className)}
      disabled={disabled || isLoading}
      {...props}
    >
      {isLoading ? (
        <>
          <svg className="animate-spin h-4 w-4" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24">
            <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4"></circle>
            <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"></path>
          </svg>
          <span>Loading...</span>
        </>
      ) : (
        <>
          {leftIcon && <span className="shrink-0">{leftIcon}</span>}
          <span>{children}</span>
          {rightIcon && <span className="shrink-0">{rightIcon}</span>}
        </>
      )}
    </button>
  );
}

