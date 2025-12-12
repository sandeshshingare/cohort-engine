import { useEffect, useState, useMemo } from 'react';
import { Link } from 'react-router-dom';
import { 
  Users, 
  Search, 
  Filter,
  Play,
  Pause,
  Trash2,
  ExternalLink,
  Clock,
  RefreshCw,
  ChevronUp,
  ChevronDown,
  X,
  AlertCircle,
  PlusCircle
} from 'lucide-react';
import { cohortApi } from '../api/client';
import type { Cohort, CohortStatus } from '../types/cohort';
import { STATUS_CONFIG } from '../types/cohort';
import { useToast } from '../components/Toast';
import Card from '../components/ui/Card';
import Badge from '../components/ui/Badge';
import Button from '../components/ui/Button';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import EmptyState from '../components/ui/EmptyState';
import Skeleton from '../components/ui/Skeleton';
import { Table, TableHeader, TableBody, TableRow, TableHead, TableCell } from '../components/ui/Table';
import clsx from 'clsx';
import { formatDistanceToNow } from 'date-fns';

type SortField = 'name' | 'status' | 'createdAt' | 'ttlSeconds';
type SortDirection = 'asc' | 'desc';

function StatusBadge({ status }: { status: CohortStatus }) {
  const config = STATUS_CONFIG[status];
  const variantMap: Record<CohortStatus, 'default' | 'success' | 'warning' | 'error' | 'info'> = {
    PENDING: 'default',
    DEPLOYING: 'warning',
    RUNNING: 'success',
    PAUSED: 'info',
    FAILED: 'error',
    DELETED: 'default',
  };
  
  return (
    <Badge variant={variantMap[status]} dot={status === 'RUNNING'}>
      <span className="flex items-center gap-1.5">
        {status === 'DEPLOYING' && <RefreshCw className="w-3 h-3 animate-spin shrink-0" />}
        {status === 'FAILED' && <AlertCircle className="w-3 h-3 shrink-0" />}
      {config.label}
    </span>
    </Badge>
  );
}

export default function CohortList() {
  const [cohorts, setCohorts] = useState<Cohort[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<CohortStatus | 'ALL'>('ALL');
  const [actionLoading, setActionLoading] = useState<string | null>(null);
  const [sortField, setSortField] = useState<SortField>('createdAt');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');
  const [currentPage, setCurrentPage] = useState(1);
  const itemsPerPage = 10;
  const toast = useToast();

  const fetchCohorts = async (showToast = false) => {
    setLoading(true);
    try {
      const data = await cohortApi.list();
      setCohorts(data);
      if (showToast) {
        toast.success(`Loaded ${data.length} cohort${data.length !== 1 ? 's' : ''}`);
      }
    } catch (error) {
      console.error('Failed to fetch cohorts:', error);
      toast.error('Failed to load cohorts');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchCohorts();
  }, []);

  const handleSort = (field: SortField) => {
    if (sortField === field) {
      setSortDirection(sortDirection === 'asc' ? 'desc' : 'asc');
    } else {
      setSortField(field);
      setSortDirection('asc');
    }
  };

  const filteredAndSortedCohorts = useMemo(() => {
    let filtered = cohorts
      .filter(c => statusFilter === 'ALL' || c.status === statusFilter)
      .filter(c => 
        c.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        c.description?.toLowerCase().includes(searchQuery.toLowerCase())
      );

    filtered.sort((a, b) => {
      let aVal: any, bVal: any;
      
      switch (sortField) {
        case 'name':
          aVal = a.name.toLowerCase();
          bVal = b.name.toLowerCase();
          break;
        case 'status':
          aVal = a.status;
          bVal = b.status;
          break;
        case 'createdAt':
          aVal = new Date(a.createdAt).getTime();
          bVal = new Date(b.createdAt).getTime();
          break;
        case 'ttlSeconds':
          aVal = a.ttlSeconds || 0;
          bVal = b.ttlSeconds || 0;
          break;
      }
      
      if (aVal < bVal) return sortDirection === 'asc' ? -1 : 1;
      if (aVal > bVal) return sortDirection === 'asc' ? 1 : -1;
      return 0;
    });

    return filtered;
  }, [cohorts, statusFilter, searchQuery, sortField, sortDirection]);

  const totalPages = Math.ceil(filteredAndSortedCohorts.length / itemsPerPage);
  const paginatedCohorts = filteredAndSortedCohorts.slice(
    (currentPage - 1) * itemsPerPage,
    currentPage * itemsPerPage
  );

  useEffect(() => {
    setCurrentPage(1);
  }, [statusFilter, searchQuery]);

  const [pendingOperations, setPendingOperations] = useState<Record<string, 'pause' | 'resume'>>({});

  const handlePause = async (id: string) => {
    setActionLoading(id);
    setPendingOperations(prev => ({ ...prev, [id]: 'pause' }));
    try {
      await cohortApi.pause(id);
      // Immediately update local state to show DEPLOYING status
      setCohorts(prev => prev.map(c => 
        c.id === id ? { ...c, status: 'DEPLOYING' as CohortStatus } : c
      ));
      toast.success('Pause operation initiated');
      // Start polling for status updates
      pollCohortStatus(id);
    } catch (error) {
      console.error('Failed to pause cohort:', error);
      toast.error('Failed to initiate pause operation');
      setActionLoading(null);
      setPendingOperations(prev => {
        const newOps = { ...prev };
        delete newOps[id];
        return newOps;
      });
    }
  };

  const handleResume = async (id: string) => {
    setActionLoading(id);
    setPendingOperations(prev => ({ ...prev, [id]: 'resume' }));
    try {
      await cohortApi.resume(id);
      // Immediately update local state to show DEPLOYING status
      setCohorts(prev => prev.map(c => 
        c.id === id ? { ...c, status: 'DEPLOYING' as CohortStatus } : c
      ));
      toast.success('Resume operation initiated');
      // Start polling for status updates
      pollCohortStatus(id);
    } catch (error) {
      console.error('Failed to resume cohort:', error);
      toast.error('Failed to initiate resume operation');
      setActionLoading(null);
      setPendingOperations(prev => {
        const newOps = { ...prev };
        delete newOps[id];
        return newOps;
      });
    }
  };

  // Poll for status updates when cohort is in DEPLOYING state
  const pollCohortStatus = (id: string, maxAttempts = 30) => {
    let attempts = 0;
    const pollInterval = setInterval(async () => {
      attempts++;
      try {
        const updatedCohort = await cohortApi.get(id);
        setCohorts(prev => prev.map(c => 
          c.id === id ? updatedCohort : c
        ));
        
        // Stop polling if status is no longer DEPLOYING
        if (updatedCohort.status !== 'DEPLOYING') {
          clearInterval(pollInterval);
          setActionLoading(null);
          
          // Show success message based on pending operation and final status
          const operation = pendingOperations[id];
          if (updatedCohort.status === 'PAUSED' && operation === 'pause') {
            toast.success('Cohort paused successfully');
          } else if (updatedCohort.status === 'RUNNING' && operation === 'resume') {
            toast.success('Cohort resumed successfully');
          } else if (updatedCohort.status === 'FAILED') {
            toast.error(updatedCohort.errorMessage || 'Operation failed');
          }
          
          // Clear pending operation
          setPendingOperations(prev => {
            const newOps = { ...prev };
            delete newOps[id];
            return newOps;
          });
        } else if (attempts >= maxAttempts) {
          clearInterval(pollInterval);
          setActionLoading(null);
          setPendingOperations(prev => {
            const newOps = { ...prev };
            delete newOps[id];
            return newOps;
          });
          toast.warning('Status update timeout - please refresh manually');
        }
      } catch (error) {
        console.error('Failed to poll status:', error);
        if (attempts >= maxAttempts) {
          clearInterval(pollInterval);
          setActionLoading(null);
          setPendingOperations(prev => {
            const newOps = { ...prev };
            delete newOps[id];
            return newOps;
          });
        }
      }
    }, 2000); // Poll every 2 seconds
    
    // Return cleanup function
    return () => clearInterval(pollInterval);
  };

  const handleDelete = async (id: string) => {
    if (!confirm('Are you sure you want to delete this cohort? This action cannot be undone.')) return;
    setActionLoading(id);
    try {
      await cohortApi.delete(id);
      await fetchCohorts();
      toast.success('Cohort deleted successfully');
    } catch (error) {
      console.error('Failed to delete cohort:', error);
      toast.error('Failed to delete cohort');
    } finally {
      setActionLoading(null);
    }
  };

  const statusCounts = {
    ALL: cohorts.length,
    RUNNING: cohorts.filter(c => c.status === 'RUNNING').length,
    PAUSED: cohorts.filter(c => c.status === 'PAUSED').length,
    FAILED: cohorts.filter(c => c.status === 'FAILED').length,
    PENDING: cohorts.filter(c => c.status === 'PENDING').length,
    DEPLOYING: cohorts.filter(c => c.status === 'DEPLOYING').length,
  };

  const statusOptions: Array<{ value: CohortStatus | 'ALL'; label: string }> = [
    { value: 'ALL', label: `All (${statusCounts.ALL})` },
    { value: 'RUNNING', label: `Running (${statusCounts.RUNNING})` },
    { value: 'PAUSED', label: `Paused (${statusCounts.PAUSED})` },
    { value: 'DEPLOYING', label: `Deploying (${statusCounts.DEPLOYING})` },
    { value: 'FAILED', label: `Failed (${statusCounts.FAILED})` },
    { value: 'PENDING', label: `Pending (${statusCounts.PENDING})` },
  ];

  return (
    <div className="space-y-6 animate-fade-in">
      {/* Header */}
      <div className="flex items-start justify-between gap-6">
        <div className="flex-1">
          <div className="flex items-center gap-3 mb-3">
            <div className="p-3 rounded-xl bg-gradient-to-br from-electric-500/20 to-mint-500/20 shadow-lg shadow-electric-500/10">
              <Users className="w-7 h-7 text-electric-400" strokeWidth={2} />
            </div>
            <h1 className="text-4xl font-bold text-carbon-50 tracking-tight">Cohorts</h1>
          </div>
          <p className="text-carbon-400 text-base leading-relaxed max-w-2xl">
            Manage your user segmentation cohorts. Create, monitor, and control behavioral segments across your user base.
          </p>
        </div>
        <Link to="/cohorts/new">
          <Button variant="primary" size="md" leftIcon={<PlusCircle className="w-5 h-5" />}>
          Create Cohort
          </Button>
        </Link>
      </div>

      {/* Filters */}
      <Card padding="sm">
        <div className="flex flex-wrap items-center gap-4">
          <div className="flex-1 min-w-[240px] max-w-lg">
            <Input
              leftIcon={<Search className="w-4 h-4" />}
            placeholder="Search by name or description..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
              rightIcon={searchQuery && (
                <button
                  onClick={() => setSearchQuery('')}
                  className="text-carbon-500 hover:text-carbon-300 transition-colors"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
          />
        </div>

        <div className="flex items-center gap-3">
            <div className="flex items-center gap-2 px-3 py-2 bg-carbon-850/60 border border-carbon-800/50 rounded-xl">
              <Filter className="w-4 h-4 text-carbon-500 shrink-0" />
              <span className="text-xs font-semibold text-carbon-500 uppercase tracking-wider">Filter:</span>
            </div>
            <Select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as CohortStatus | 'ALL')}
              className="w-56"
              >
              {statusOptions.map(opt => (
                <option key={opt.value} value={opt.value}>{opt.label}</option>
            ))}
            </Select>
          </div>

          <Button
            variant="secondary"
            onClick={() => fetchCohorts(true)}
            disabled={loading}
            leftIcon={<RefreshCw className={clsx('w-4 h-4', loading && 'animate-spin')} />}
          >
            Refresh
          </Button>
        </div>
      </Card>

      {/* Table */}
      <Card padding="none" className="overflow-hidden">
        {loading ? (
          <div className="p-12">
            <div className="space-y-4">
              {[1, 2, 3, 4, 5].map(i => (
                <div key={i} className="flex items-center gap-4">
                  <Skeleton variant="circular" width={48} height={48} />
                  <div className="flex-1 space-y-2">
                    <Skeleton className="h-5 w-48" />
                    <Skeleton className="h-4 w-64" />
                  </div>
                  <Skeleton className="h-6 w-20" />
                  <Skeleton className="h-6 w-16" />
                  <Skeleton className="h-8 w-24" />
                </div>
              ))}
            </div>
          </div>
        ) : filteredAndSortedCohorts.length === 0 ? (
          <EmptyState
            icon={<Users className="w-12 h-12" />}
            title={searchQuery || statusFilter !== 'ALL' ? 'No cohorts match your filters' : 'No cohorts yet'}
            description={searchQuery || statusFilter !== 'ALL' 
              ? 'Try adjusting your search or filter criteria'
              : 'Get started by creating your first cohort to segment users based on behavioral events.'}
            action={!searchQuery && statusFilter === 'ALL' && (
              <Link to="/cohorts/new">
                <Button variant="primary" leftIcon={<Users className="w-4 h-4" />}>
                  Create Your First Cohort
                </Button>
              </Link>
            )}
          />
        ) : (
          <>
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead 
                    sortable 
                    sortDirection={sortField === 'name' ? sortDirection : null}
                    onSort={() => handleSort('name')}
                  >
                    Name
                  </TableHead>
                  <TableHead 
                    sortable 
                    sortDirection={sortField === 'status' ? sortDirection : null}
                    onSort={() => handleSort('status')}
                  >
                    Status
                  </TableHead>
                  <TableHead 
                    sortable 
                    sortDirection={sortField === 'ttlSeconds' ? sortDirection : null}
                    onSort={() => handleSort('ttlSeconds')}
                  >
                    TTL
                  </TableHead>
                  <TableHead 
                    sortable 
                    sortDirection={sortField === 'createdAt' ? sortDirection : null}
                    onSort={() => handleSort('createdAt')}
                  >
                    Created
                  </TableHead>
                  <TableHead className="text-right">Actions</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {paginatedCohorts.map((cohort) => (
                  <TableRow 
                  key={cohort.id} 
                    className="animate-slide-up"
                >
                    <TableCell>
                      <Link to={`/cohorts/${cohort.id}`} className="group flex items-center gap-4">
                        <div className="w-12 h-12 rounded-xl bg-gradient-to-br from-electric-500/25 to-mint-500/25 flex items-center justify-center group-hover:from-electric-500/35 group-hover:to-mint-500/35 transition-all duration-200 shadow-lg shadow-electric-500/10 shrink-0">
                          <Users className="w-6 h-6 text-electric-400" />
                        </div>
                        <div className="min-w-0">
                          <p className="font-semibold text-base text-carbon-100 group-hover:text-electric-400 transition-colors mb-1 truncate">
                            {cohort.name}
                          </p>
                          <p className="text-sm text-carbon-400 truncate max-w-[300px]">
                            {cohort.description || 'No description'}
                          </p>
                      </div>
                    </Link>
                    </TableCell>
                    <TableCell>
                    <div className="flex flex-col gap-1">
                      <StatusBadge status={cohort.status} />
                      {cohort.status === 'FAILED' && cohort.errorMessage && (
                        <span className="text-xs text-coral-400 truncate max-w-[300px]" title={cohort.errorMessage}>
                          {cohort.errorMessage.substring(0, 50)}...
                        </span>
                      )}
                    </div>
                    </TableCell>
                    <TableCell>
                    {cohort.ttlSeconds ? (
                        <span className="text-carbon-300 flex items-center gap-1.5">
                        <Clock className="w-4 h-4 text-carbon-500" />
                        {cohort.ttlSeconds >= 3600 
                          ? `${Math.floor(cohort.ttlSeconds / 3600)}h` 
                          : `${Math.floor(cohort.ttlSeconds / 60)}m`}
                      </span>
                    ) : (
                      <span className="text-carbon-500">Permanent</span>
                    )}
                    </TableCell>
                    <TableCell className="text-sm text-carbon-400">
                    {formatDistanceToNow(new Date(cohort.createdAt), { addSuffix: true })}
                    </TableCell>
                    <TableCell>
                    <div className="flex items-center justify-end gap-2">
                        <Link to={`/cohorts/${cohort.id}`}>
                          <Button
                            variant="ghost"
                            size="sm"
                            leftIcon={<ExternalLink className="w-4 h-4" />}
                            aria-label="View cohort details"
                          >
                            View
                          </Button>
                      </Link>
                      
                      {cohort.status === 'RUNNING' && (
                          <Button
                            variant="ghost"
                            size="sm"
                          onClick={() => handlePause(cohort.id)}
                          disabled={actionLoading === cohort.id}
                            leftIcon={<Pause className="w-4 h-4" />}
                            aria-label="Pause cohort"
                          >
                            Pause
                          </Button>
                      )}
                      
                      {cohort.status === 'PAUSED' && (
                          <Button
                            variant="ghost"
                            size="sm"
                          onClick={() => handleResume(cohort.id)}
                          disabled={actionLoading === cohort.id}
                            leftIcon={<Play className="w-4 h-4" />}
                            aria-label="Resume cohort"
                          >
                            Resume
                          </Button>
                      )}
                      
                      {cohort.status === 'DEPLOYING' && (
                        <span className="text-xs text-amber-400 flex items-center gap-1">
                          <RefreshCw className="w-3 h-3 animate-spin" />
                          Processing...
                        </span>
                      )}
                      
                      {cohort.status !== 'DELETED' && (
                          <Button
                            variant="danger"
                            size="sm"
                          onClick={() => handleDelete(cohort.id)}
                          disabled={actionLoading === cohort.id}
                            leftIcon={<Trash2 className="w-4 h-4" />}
                          >
                            Delete
                          </Button>
                      )}
                    </div>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>

            {/* Pagination */}
            {totalPages > 1 && (
              <div className="flex items-center justify-between px-6 py-4 border-t border-carbon-800/60">
                <div className="text-sm text-carbon-400">
                  Showing {(currentPage - 1) * itemsPerPage + 1} to {Math.min(currentPage * itemsPerPage, filteredAndSortedCohorts.length)} of {filteredAndSortedCohorts.length} cohorts
                </div>
                <div className="flex items-center gap-2">
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => setCurrentPage(p => Math.max(1, p - 1))}
                    disabled={currentPage === 1}
                    leftIcon={<ChevronUp className="w-4 h-4 rotate-90" />}
                  >
                    Previous
                  </Button>
                  <div className="flex items-center gap-1">
                    {Array.from({ length: totalPages }, (_, i) => i + 1)
                      .filter(page => 
                        page === 1 || 
                        page === totalPages || 
                        (page >= currentPage - 1 && page <= currentPage + 1)
                      )
                      .map((page, idx, arr) => (
                        <div key={page} className="flex items-center gap-1">
                          {idx > 0 && arr[idx - 1] !== page - 1 && (
                            <span className="text-carbon-600 px-2">...</span>
                          )}
                          <Button
                            variant={currentPage === page ? 'primary' : 'ghost'}
                            size="sm"
                            onClick={() => setCurrentPage(page)}
                            className="min-w-[2.5rem]"
                          >
                            {page}
                          </Button>
                        </div>
                      ))}
      </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => setCurrentPage(p => Math.min(totalPages, p + 1))}
                    disabled={currentPage === totalPages}
                    rightIcon={<ChevronDown className="w-4 h-4 rotate-90" />}
                  >
                    Next
                  </Button>
                </div>
              </div>
            )}
          </>
        )}
      </Card>
    </div>
  );
}
