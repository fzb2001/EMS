export type Role = 'ADMIN' | 'EQUIP_MANAGER' | 'TECHNICIAN' | 'OPERATOR'

export interface UserInfo {
  id: number
  username: string
  realName: string
  phone?: string | null
  role: Role
  roleLabel: string
  deptId: number | null
  deptName: string | null
  isSupervisor: boolean
  status?: number
  createdAt?: string
}

export interface LoginPayload {
  username: string
  password: string
}

export interface LoginResult {
  token: string
  user: UserInfo
}

export interface ChangePasswordPayload {
  oldPassword: string
  newPassword: string
}

export interface PageResult<T> {
  list: T[]
  total: number
  pageNum: number
  pageSize: number
}

export interface EnumOption {
  value: string
  label: string
}

export type EnumMap = Record<string, EnumOption[]>

export interface Department {
  id: number
  name: string
  code: string
  sortOrder: number
  status: number
  createdAt?: string
}

export interface UserOption {
  id: number
  username: string
  realName: string
  deptId: number | null
  deptName: string | null
}

export interface UserPayload {
  username?: string
  realName: string
  phone?: string
  role: Role
  deptId: number | null
  isSupervisor: boolean
  password?: string
}

export interface UserQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  role?: Role | ''
  deptId?: number | null
  status?: number | ''
}

export interface DictItem {
  id: number
  typeCode: string
  typeName: string
  itemCode: string
  itemLabel: string
  sortOrder: number
  status: number
  remark: string | null
  createdAt?: string
}

export interface DictItemPayload {
  typeCode: string
  typeName: string
  itemCode: string
  itemLabel: string
  sortOrder: number
  status: number
  remark: string
}

export interface DictOption {
  typeCode: string
  typeName: string
  itemCode: string
  itemLabel: string
  sortOrder: number
}

export interface DepartmentPayload {
  name: string
  code: string
  sortOrder: number
  status: number
}

export interface LocationNode {
  id: number
  parentId: number
  level: number
  name: string
  code: string
  sortOrder: number
  children: LocationNode[]
}

export interface CategoryNode {
  id: number
  parentId: number
  name: string
  code: string
  sortOrder: number
  children: CategoryNode[]
}

export interface LocationPayload {
  parentId: number
  name: string
  code: string
  sortOrder: number
}

export interface CategoryPayload {
  name: string
  code: string
  parentId: number
  sortOrder: number
}

export type EquipmentStatusValue = 'RUNNING' | 'MAINTENANCE' | 'STOPPED' | 'SCRAPPED'

export interface ActiveOrder {
  id: number
  orderNo: string
  status: string
  statusLabel: string
  priority: string
  priorityLabel: string
  reporterName: string
  faultDesc: string
  createdAt: string
  assigneeName: string | null
}

export interface Equipment {
  id: number
  code: string
  name: string
  categoryId: number | null
  categoryName: string | null
  locationId: number | null
  locationPath: string
  deptId: number | null
  deptName: string | null
  model: string | null
  manufacturer: string | null
  purchaseDate: string | null
  status: EquipmentStatusValue
  statusLabel: string
  manualMaintenance: boolean
  qrCodeUrl: string | null
  remark: string | null
  createdAt: string
  activeOrder: ActiveOrder | null
}

export interface EquipmentPayload {
  name: string
  categoryId: number | null
  locationId: number | null
  model: string
  manufacturer: string
  purchaseDate: string
  remark: string
}

export interface EquipmentQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  deptId?: number | null
  categoryId?: number | null
  locationId?: number | null
  status?: EquipmentStatusValue | ''
}

// ---------- M2 排班 ----------

export interface ScheduleItem {
  id: number
  dutyDate: string
  technicianId: number
  technicianName: string | null
  remark: string | null
  createdAt?: string
}

export interface ScheduleCreatePayload {
  dutyDate: string
  technicianIds: number[]
  remark?: string
}

export interface ScheduleCopyPayload {
  fromWeekStart: string
  toWeekStart: string
}

export interface ScheduleCopyResult {
  inserted: number
  skipped: number
}

// ---------- M2 报修与工单 ----------

export type WorkOrderStatusValue =
  | 'PENDING'
  | 'ASSIGNED'
  | 'IN_PROGRESS'
  | 'WAITING_CONFIRM'
  | 'CLOSED'
  | 'CANCELLED'

export type PriorityValue = 'URGENT' | 'NORMAL' | 'LOW'

export type RequestStatusValue = 'SUBMITTED' | 'CANCELLED'

export interface WorkOrderItem {
  id: number
  orderNo: string
  orderType: string
  orderTypeLabel: string
  equipmentId: number | null
  equipmentName: string | null
  equipmentCode: string | null
  faultDesc: string | null
  status: WorkOrderStatusValue
  statusLabel: string
  priority: PriorityValue
  priorityLabel: string
  assigneeId: number | null
  assigneeName: string | null
  deptId: number | null
  deptName: string | null
  assignedAt: string | null
  createdAt: string
  downtime: boolean
  overdue: boolean
}

export interface WorkOrderQuery {
  pageNum: number
  pageSize: number
  orderNo?: string
  equipmentKeyword?: string
  status?: WorkOrderStatusValue[]
  priority?: PriorityValue | ''
  assigneeId?: number | null
  deptId?: number | null
  startDate?: string
  endDate?: string
  overdueOnly?: boolean
  sort?: string
}

export interface WorkOrderBrief {
  id: number
  orderNo: string
  status: WorkOrderStatusValue
  statusLabel: string
  version: number
}

export interface WorkOrderLog {
  id: number
  action: string
  actionLabel: string
  operatorId: number
  operatorName: string
  remark: string | null
  createdAt: string
}

export interface EquipmentBrief {
  id: number
  code: string
  name: string
  categoryName: string | null
  locationPath: string | null
  deptName: string | null
  status: string
  statusLabel: string | null
}

export interface WorkOrderRequestInfo {
  id: number
  requestNo: string
  reporterId: number
  reporterName: string | null
  faultDesc: string
  priority: PriorityValue
  priorityLabel: string
  isDowntime: boolean
  downtimeStart: string | null
  photos: string[]
  createdAt: string
}

export interface WorkOrderSupplementItem {
  id: number
  supplementNo: string
  applicantName: string | null
  supplementDesc: string
  status: string
  isProxy: boolean
  approvedByName: string | null
  createdAt: string
}

export interface WorkOrderUsageItem {
  id: number
  partId: number
  partName: string | null
  quantity: number
  unitPrice: number
  amount: number
  usedAt: string
}

export interface WorkOrderDetail {
  id: number
  orderNo: string
  orderType: string
  orderTypeLabel: string
  status: WorkOrderStatusValue
  statusLabel: string
  priority: PriorityValue
  priorityLabel: string
  assigneeId: number | null
  assigneeName: string | null
  deptId: number | null
  deptName: string | null
  overdue: boolean
  assignedAt: string | null
  acceptedAt: string | null
  completedAt: string | null
  confirmedAt: string | null
  closedAt: string | null
  cancelledAt: string | null
  createdAt: string
  faultCause: string | null
  repairAction: string | null
  workHours: number | null
  recoveryTime: string | null
  downtimeMinutes: number | null
  rejectCount: number
  rejectReason: string | null
  cancelReason: string | null
  equipmentRestored: number | null
  shortageFlag: boolean
  version: number
  equipment: EquipmentBrief | null
  request: WorkOrderRequestInfo | null
  supplements: WorkOrderSupplementItem[]
  usages: WorkOrderUsageItem[]
  logs: WorkOrderLog[]
}

export interface RepairItem {
  id: number
  requestNo: string
  equipmentId: number
  equipmentCode: string | null
  equipmentName: string | null
  deptId: number | null
  deptName: string | null
  reporterId: number
  reporterName: string | null
  faultDesc: string
  priority: PriorityValue
  priorityLabel: string
  isDowntime: boolean
  status: RequestStatusValue
  statusLabel: string
  createdAt: string
  photos: string[]
  workOrderId: number | null
  orderNo: string | null
  orderStatus: WorkOrderStatusValue | null
  orderStatusLabel: string | null
  assigneeName: string | null
  canCancel: boolean
}

export interface RepairDetail {
  id: number
  requestNo: string
  equipmentId: number
  equipmentCode: string | null
  equipmentName: string | null
  deptId: number | null
  deptName: string | null
  reporterId: number
  reporterName: string | null
  faultDesc: string
  priority: PriorityValue
  priorityLabel: string
  isDowntime: boolean
  downtimeStart: string | null
  photos: string[]
  status: RequestStatusValue
  statusLabel: string
  cancelReason: string | null
  cancelledAt: string | null
  createdAt: string
  canCancel: boolean
  workOrder: WorkOrderDetail | null
}

export interface RepairQuery {
  pageNum: number
  pageSize: number
  status?: RequestStatusValue | ''
  deptId?: number | null
  equipmentId?: number | null
  keyword?: string
  priority?: PriorityValue | ''
  startDate?: string
  endDate?: string
}

export interface SubmitRepairPayload {
  equipmentId: number
  faultDesc: string
  priority: PriorityValue
  isDowntime: boolean
  photos: string[]
}

export interface SubmitRepairResult {
  requestId: number
  requestNo: string
  workOrderId: number
  orderNo: string
  status: WorkOrderStatusValue
  statusLabel: string
  assigneeName: string | null
}

export interface RepairConflictData {
  conflictType: string
  activeOrderId: number | null
  orderNo: string | null
  status: string | null
  reporterName: string | null
}

export interface ScanEquipment {
  id: number
  code: string
  name: string
  categoryName: string | null
  locationPath: string
  deptId: number
  status: EquipmentStatusValue
  statusLabel: string
}

export interface ScanResult {
  equipment: ScanEquipment
  activeOrder: ActiveOrder | null
}

export interface UploadResult {
  url: string
  name: string
}

// ---------- M3 备件 ----------

export interface Part {
  id: number
  partNo: string
  name: string
  spec: string | null
  unit: string
  price: number
  stockQty: number
  safetyStock: number
  lowStock: boolean
  createdAt: string
}

export interface PartQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  lowStock?: boolean
}

export interface PartPayload {
  name: string
  spec?: string
  unit?: string
  price?: number
  stockQty?: number
  safetyStock?: number
}

export interface StockAdjustPayload {
  changeType: 'IN' | 'ADJUST'
  quantity: number
  remark: string
}

export interface StockAdjustResult {
  partId: number
  stockQtyAfter: number
}

export interface StockLogItem {
  id: number
  partId: number
  partNo: string | null
  partName: string | null
  changeType: 'IN' | 'OUT' | 'ADJUST'
  changeTypeLabel: string
  quantity: number
  beforeQty: number
  afterQty: number
  refId: number | null
  operatorId: number | null
  operatorName: string | null
  remark: string | null
  createdAt: string
}

export interface StockLogQuery {
  pageNum: number
  pageSize: number
  partId?: number | null
  changeType?: 'IN' | 'OUT' | 'ADJUST' | ''
  startDate?: string
  endDate?: string
}

export interface SpareUsageItem {
  id: number
  workOrderId: number
  orderNo: string | null
  equipmentName: string | null
  partId: number
  partNo: string | null
  partName: string | null
  spec: string | null
  unit: string | null
  quantity: number
  unitPrice: number
  amount: number
  usedBy: number
  usedByName: string | null
  usedAt: string
}

export interface SpareUsageQuery {
  pageNum: number
  pageSize: number
  workOrderId?: number | null
  partId?: number | null
  startDate?: string
  endDate?: string
}

export interface SpareUsagePayload {
  workOrderId: number
  partId: number
  quantity: number
}

export interface SpareUsageResult {
  usageId: number
  stockQtyAfter: number
  amount: number
}

// ---------- M3 补充报修 ----------

export type SupplementStatusValue =
  | 'PENDING_APPROVAL'
  | 'MERGED'
  | 'REJECTED'
  | 'WITHDRAWN'
  | 'INVALID'

export interface SupplementRecord {
  id: number
  supplementNo: string
  requestId: number
  workOrderId: number
  orderNo: string | null
  requestNo: string | null
  equipmentId: number
  equipmentName: string | null
  equipmentCode: string | null
  deptId: number | null
  deptName: string | null
  applicantId: number
  applicantName: string | null
  supplementDesc: string
  photos: string[]
  status: SupplementStatusValue
  statusLabel: string
  approvedBy: number | null
  approvedByName: string | null
  approvedAt: string | null
  isProxy: boolean
  rejectReason: string | null
  createdAt: string
  reporterId: number | null
  reporterName: string | null
  reporterActive: boolean
  canApprove: boolean
  canReject: boolean
  canWithdraw: boolean
  canProxy: boolean
  proxyReason: 'TIMEOUT' | 'REPORTER_INACTIVE' | null
}

export interface SupplementAction {
  status: SupplementStatusValue
  statusLabel: string
  isProxy: boolean
  approvedBy: number | null
  approvedByName: string | null
}

export interface SupplementQuery {
  pageNum: number
  pageSize: number
  status?: SupplementStatusValue | ''
  workOrderId?: number | null
  applicantId?: number | null
  keyword?: string
}

export interface SupplementCreatePayload {
  workOrderId: number
  supplementDesc: string
  photos?: string[]
}

// ---------- M3 通知 ----------

export interface NotificationMessage {
  id: number
  msgType: string
  msgTypeLabel: string
  title: string
  content: string
  refType: string | null
  refId: number | null
  isRead: boolean
  readAt: string | null
  createdAt: string
}

export interface NotificationQuery {
  pageNum: number
  pageSize: number
  unreadOnly?: boolean
}

// ---------- M4 统计报表 ----------

export type StatDimension = 'EQUIPMENT' | 'CATEGORY' | 'DEPT'

export interface StatQueryParams {
  startDate?: string
  endDate?: string
  deptId?: number | null
  categoryId?: number | null
}

export interface StatOverview {
  startDate: string
  endDate: string
  equipmentCount: number
  faultCount: number
  faultRate: number | null
  totalDowntimeMinutes: number
  mtbfHours: number | null
  mttrHours: number | null
  responseHours: number | null
  totalWorkHours: number
  totalPartsAmount: number
  shortageOrderCount: number
  urgentOrderCount: number
  timelyOrderCount: number
  timelyRate: number | null
}

export interface FaultSummary {
  faultCount: number
  equipmentCount: number
  faultRate: number | null
  totalDowntimeMinutes: number
  mtbfHours: number | null
  mttrHours: number | null
  responseHours: number | null
  urgentOrderCount: number
  timelyOrderCount: number
  timelyRate: number | null
}

export interface FaultRow {
  dimensionId: number
  dimensionName: string
  dimensionCode: string | null
  equipmentCount: number
  faultCount: number
  faultRate: number | null
  downtimeMinutes: number
  mtbfHours: number | null
  mttrHours: number | null
  responseHours: number | null
}

export interface FaultReport {
  summary: FaultSummary
  rows: FaultRow[]
}

export interface WorkloadRow {
  userId: number
  userName: string
  acceptedCount: number
  completedCount: number
  closedCount: number
  rejectCount: number
  workHours: number
}

export interface WorkloadReport {
  rows: WorkloadRow[]
}

export interface PartsRow {
  partId: number
  partNo: string
  partName: string
  spec: string | null
  unit: string
  quantity: number
  amount: number
}

export interface PartsSummary {
  totalQuantity: number
  totalAmount: number
  shortageOrderCount: number
}

export interface PartsReport {
  rows: PartsRow[]
  summary: PartsSummary
}


// ---------- M5 PM 预防性维护 / 设备维修历史 ----------

export type PmPlanStatusValue = 'ACTIVE' | 'SUSPENDED' | 'DISABLED'

export interface PmPlan {
  id: number
  equipmentId: number
  equipmentCode: string | null
  equipmentName: string | null
  name: string
  maintainItems: string
  cycleDays: number
  nextDueDate: string
  ownerId: number | null
  ownerName: string | null
  status: PmPlanStatusValue
  statusLabel: string
  overdue: boolean
  overdueSince: string | null
  skipCount: number
  lastGeneratedDate: string | null
  generatedCount: number
  closedCount: number
  createdAt: string
}

export interface PmPlanPayload {
  equipmentId: number | null
  name: string
  maintainItems: string
  cycleDays: number
  nextDueDate: string
  ownerId: number | null
}

export interface PmPlanQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  status?: PmPlanStatusValue | ''
  equipmentId?: number | null
}

export interface PmGenerateResult {
  workOrderId: number
  orderNo: string
  status: string
  statusLabel: string
  assigneeId: number | null
  assigneeName: string | null
  nextDueDate: string
}

export interface PmGenerationLog {
  id: number
  planId: number
  planName: string
  equipmentName: string | null
  dueDate: string
  workOrderId: number | null
  workOrderNo: string | null
  result: string
  resultLabel: string
  reason: string | null
  createdAt: string
}

export interface PmGenerationLogQuery {
  pageNum: number
  pageSize: number
  planId?: number | null
  result?: string
  keyword?: string
}

export interface EquipmentHistoryItem {
  id: number
  orderNo: string
  orderType: 'FAULT' | 'PM'
  orderTypeLabel: string
  status: string
  statusLabel: string
  priority: string
  priorityLabel: string
  assigneeId: number | null
  assigneeName: string | null
  faultDesc: string | null
  createdAt: string
  acceptedAt: string | null
  completedAt: string | null
  closedAt: string | null
  cancelledAt: string | null
  workHours: number | null
  downtimeMinutes: number | null
  faultCause: string | null
  repairAction: string | null
  shortageFlag: boolean
  overdue: boolean
}
