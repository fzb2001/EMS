import { http, service } from '@/api/http'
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

export type StatExportReport = 'fault' | 'workload' | 'parts'

/** 导出统计报表 Excel（返回二进制流，文件名由调用方生成） */
export function exportStatReport(
  report: StatExportReport,
  params: StatQueryParams & { dimension?: StatDimension }
): Promise<Blob> {
  const query: Record<string, unknown> = { report, ...buildQuery(params) }
  if (report === 'fault' && params.dimension) {
    query.dimension = params.dimension
  }
  return service.get('/stat/export', {
    params: query,
    responseType: 'blob'
  }) as unknown as Promise<Blob>
}
