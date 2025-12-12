import clsx from 'clsx';

interface SkeletonProps {
  className?: string;
  variant?: 'text' | 'circular' | 'rectangular';
  width?: string | number;
  height?: string | number;
}

export default function Skeleton({ className, variant = 'rectangular', width, height }: SkeletonProps) {
  const baseStyles = 'bg-gradient-to-r from-carbon-850/60 via-carbon-800/60 to-carbon-850/60 bg-[length:200%_100%] animate-shimmer';
  
  const variants = {
    text: 'h-4 rounded-md',
    circular: 'rounded-full',
    rectangular: 'rounded-xl',
  };
  
  const style: React.CSSProperties = {};
  if (width) style.width = typeof width === 'number' ? `${width}px` : width;
  if (height) style.height = typeof height === 'number' ? `${height}px` : height;
  
  return (
    <div
      className={clsx(baseStyles, variants[variant], className)}
      style={style}
      aria-label="Loading..."
    />
  );
}

