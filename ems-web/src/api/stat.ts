import { http } from '@/api/http'
import type {
  FaultReport,
  PartsReport,
  StatDimension,
  StatOverview,
  StatQueryParams,
  WorkloadReport
} from '@/types'

function buildQuery(params: StatQueryParams): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  if (params.startDate) query.startDate = params.startDate
  if (params.endDate) query.endDate = params.endDate
  if (params.deptId) query.deptId = params.deptId
  if (params.categoryId) query.categoryId = params.categoryId
  return query
}

export function fetchStatOverview(params: StatQueryParams): Promise<StatOverview> {
  return http.get<StatOverview>('/stat/overview', buildQuery(params))
}

export function fetchFaultReport(
  params: StatQueryParams & { dimension: StatDimension }
): Promise<FaultReport> {
  return http.get<FaultReport>('/stat/fault', {
    ...buildQuery(params),
    dimension: params.dimension
  })
}

export function fetchWorkloadReport(params: StatQueryParams): Promise<WorkloadReport> {
  return http.get<WorkloadReport>('/stat/workload', buildQuery(params))
}

export function fetchPartsReport(params: StatQueryParams): Promise<PartsReport> {
  return http.get<PartsReport>('/stat/parts', buildQuery(params))
}
