import { useEffect, useState } from 'react';
import { X, CheckCircle, AlertCircle, Info, AlertTriangle } from 'lucide-react';
import clsx from 'clsx';

export type ToastType = 'success' | 'error' | 'info' | 'warning';

export interface Toast {
  id: string;
  message: string;
  type: ToastType;
  duration?: number;
}

interface ToastProps {
  toast: Toast;
  onRemove: (id: string) => void;
}

function ToastItem({ toast, onRemove }: ToastProps) {
  const [isExiting, setIsExiting] = useState(false);

  useEffect(() => {
    const duration = toast.duration ?? 5000;
    const timer = setTimeout(() => {
      setIsExiting(true);
      setTimeout(() => onRemove(toast.id), 300);
    }, duration);

    return () => clearTimeout(timer);
  }, [toast.id, toast.duration, onRemove]);

  const icons = {
    success: CheckCircle,
    error: AlertCircle,
    info: Info,
    warning: AlertTriangle,
  };

  const colors = {
    success: 'bg-mint-500/20 border-mint-500/30 text-mint-400',
    error: 'bg-coral-500/20 border-coral-500/30 text-coral-400',
    info: 'bg-electric-500/20 border-electric-500/30 text-electric-400',
    warning: 'bg-amber-500/20 border-amber-500/30 text-amber-400',
  };

  const Icon = icons[toast.type];

  return (
    <div
      className={clsx(
        'glass-panel p-4 border flex items-start gap-3 min-w-[300px] max-w-md animate-slide-up',
        colors[toast.type],
        isExiting && 'opacity-0 translate-x-full transition-all duration-300'
      )}
    >
      <Icon className="w-5 h-5 shrink-0 mt-0.5" />
      <p className="flex-1 text-sm">{toast.message}</p>
      <button
        onClick={() => {
          setIsExiting(true);
          setTimeout(() => onRemove(toast.id), 300);
        }}
        className="shrink-0 text-carbon-400 hover:text-carbon-200 transition-colors"
      >
        <X className="w-4 h-4" />
      </button>
    </div>
  );
}

let toastIdCounter = 0;
const toastListeners = new Set<(toasts: Toast[]) => void>();
let toasts: Toast[] = [];

function addToast(toast: Omit<Toast, 'id'>) {
  const id = `toast-${++toastIdCounter}`;
  const newToast = { ...toast, id };
  toasts = [...toasts, newToast];
  toastListeners.forEach(listener => listener([...toasts]));
}

function removeToast(id: string) {
  toasts = toasts.filter(t => t.id !== id);
  toastListeners.forEach(listener => listener([...toasts]));
}

export function useToast() {
  const [, setCurrentToasts] = useState<Toast[]>(toasts);

  useEffect(() => {
    const listener = (newToasts: Toast[]) => setCurrentToasts(newToasts);
    toastListeners.add(listener);
    return () => {
      toastListeners.delete(listener);
    };
  }, []);

  return {
    show: (message: string, type: ToastType = 'info', duration?: number) => {
      addToast({ message, type, duration });
    },
    success: (message: string, duration?: number) => {
      addToast({ message, type: 'success', duration });
    },
    error: (message: string, duration?: number) => {
      addToast({ message, type: 'error', duration: duration ?? 7000 });
    },
    info: (message: string, duration?: number) => {
      addToast({ message, type: 'info', duration });
    },
    warning: (message: string, duration?: number) => {
      addToast({ message, type: 'warning', duration });
    },
  };
}

export function ToastContainer() {
  const [currentToasts, setCurrentToasts] = useState<Toast[]>(toasts);

  useEffect(() => {
    const listener = (newToasts: Toast[]) => setCurrentToasts(newToasts);
    toastListeners.add(listener);
    return () => {
      toastListeners.delete(listener);
    };
  }, []);

  if (currentToasts.length === 0) return null;

  return (
    <div className="fixed top-4 right-4 z-50 flex flex-col gap-2 pointer-events-none">
      {currentToasts.map(toast => (
        <div key={toast.id} className="pointer-events-auto">
          <ToastItem toast={toast} onRemove={removeToast} />
        </div>
      ))}
    </div>
  );
}

