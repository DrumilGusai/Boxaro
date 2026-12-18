export type Role =
  | "OWNER"
  | "ADMIN"
  | "WAREHOUSE_MANAGER"
  | "WAREHOUSE_STAFF"
  | "PURCHASE_OFFICER"
  | "SALES_OFFICER"
  | "ACCOUNTANT"
  | "VIEWER"
  | "PLATFORM_ADMIN";

export interface UserInfo {
  id: string;
  tenantId: string | null;
  email: string;
  fullName: string;
  role: Role;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
  user: UserInfo;
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface ProblemDetail {
  title?: string;
  status?: number;
  detail?: string;
  errors?: Record<string, string>;
}

export interface CategoryDto {
  id: string;
  name: string;
  parentId: string | null;
  parentName: string | null;
  createdAt: string;
}

export interface CategoryRequest {
  name: string;
  parentId: string | null;
}

export interface TaxRateDto {
  id: string;
  name: string;
  ratePercent: number;
  isActive: boolean;
  createdAt: string;
}

export interface TaxRateRequest {
  name: string;
  ratePercent: number;
  isActive?: boolean;
}

export interface ProductSummaryDto {
  id: string;
  sku: string;
  barcode: string | null;
  name: string;
  categoryName: string | null;
  unit: string;
  purchasePrice: number;
  sellingPrice: number;
  isActive: boolean;
}

export interface ProductDto {
  id: string;
  sku: string;
  barcode: string | null;
  name: string;
  description: string | null;
  categoryId: string | null;
  categoryName: string | null;
  unit: string;
  taxRateId: string | null;
  taxRateName: string | null;
  taxRatePercent: number | null;
  purchasePrice: number;
  sellingPrice: number;
  isActive: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ProductRequest {
  sku: string;
  barcode?: string | null;
  name: string;
  description?: string | null;
  categoryId?: string | null;
  unit: string;
  taxRateId?: string | null;
  purchasePrice: number;
  sellingPrice: number;
  isActive?: boolean;
}

export interface SupplierDto {
  id: string;
  code: string;
  name: string;
  contactName: string | null;
  email: string | null;
  phone: string | null;
  address: string | null;
  paymentTermsDays: number;
  isActive: boolean;
  createdAt: string;
}

export interface SupplierRequest {
  code: string;
  name: string;
  contactName?: string | null;
  email?: string | null;
  phone?: string | null;
  address?: string | null;
  paymentTermsDays?: number;
  isActive?: boolean;
}

export interface CustomerDto {
  id: string;
  code: string;
  name: string;
  contactName: string | null;
  email: string | null;
  phone: string | null;
  billingAddress: string | null;
  shippingAddress: string | null;
  paymentTermsDays: number;
  isActive: boolean;
  createdAt: string;
}

export interface CustomerRequest {
  code: string;
  name: string;
  contactName?: string | null;
  email?: string | null;
  phone?: string | null;
  billingAddress?: string | null;
  shippingAddress?: string | null;
  paymentTermsDays?: number;
  isActive?: boolean;
}

export interface WarehouseDto {
  id: string;
  code: string;
  name: string;
  address: string | null;
  isActive: boolean;
  createdAt: string;
}

export interface WarehouseRequest {
  code: string;
  name: string;
  address?: string | null;
  isActive?: boolean;
}

export type MovementType =
  | "PURCHASE_RECEIPT"
  | "SALE_SHIPMENT"
  | "TRANSFER_OUT"
  | "TRANSFER_IN"
  | "SALES_RETURN"
  | "PURCHASE_RETURN"
  | "ADJUSTMENT_IN"
  | "ADJUSTMENT_OUT";

export interface StockLevelDto {
  id: string;
  productId: string;
  productSku: string;
  productName: string;
  productUnit: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  quantityOnHand: number;
  avgCost: number;
  lowStockThreshold: number;
  reorderQuantity: number;
  lowStock: boolean;
  updatedAt: string;
}

export interface UpdateThresholdsRequest {
  lowStockThreshold: number;
  reorderQuantity: number;
}

export interface UpsertThresholdsRequest extends UpdateThresholdsRequest {
  productId: string;
  warehouseId: string;
}

export interface StockMovementDto {
  id: string;
  productId: string;
  productSku: string;
  productName: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  movementType: MovementType;
  quantityDelta: number;
  unitCost: number;
  balanceAfter: number;
  avgCostAfter: number;
  referenceType: string;
  referenceId: string;
  createdAt: string;
}

export interface StockMovementPageDto {
  items: StockMovementDto[];
  nextCursorCreatedAt: string | null;
  nextCursorId: string | null;
  hasMore: boolean;
}

export type PurchaseOrderStatus =
  | "DRAFT"
  | "PENDING_APPROVAL"
  | "APPROVED"
  | "REJECTED"
  | "RECEIVED"
  | "CANCELLED";

export type SalesOrderStatus =
  | "DRAFT"
  | "PENDING_APPROVAL"
  | "APPROVED"
  | "REJECTED"
  | "SHIPPED"
  | "CANCELLED";

export interface OrderItemRequest {
  productId: string;
  quantity: number;
  unitPrice: number;
}

export interface PurchaseOrderRequest {
  supplierId: string;
  warehouseId: string;
  orderDate?: string | null;
  expectedDate?: string | null;
  note?: string | null;
  items: OrderItemRequest[];
}

export interface PurchaseOrderSummaryDto {
  id: string;
  poNo: string;
  supplierId: string;
  supplierName: string;
  warehouseId: string;
  warehouseName: string;
  status: PurchaseOrderStatus;
  orderDate: string;
  expectedDate: string | null;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
  createdBy: string;
  createdAt: string;
}

export interface PurchaseOrderItemDto {
  id: string;
  productId: string;
  productSku: string;
  productName: string;
  productUnit: string;
  quantity: number;
  unitPrice: number;
  taxRatePercent: number;
  lineSubtotal: number;
  lineTax: number;
  lineTotal: number;
}

export interface PurchaseOrderDto {
  id: string;
  poNo: string;
  supplierId: string;
  supplierCode: string;
  supplierName: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  status: PurchaseOrderStatus;
  orderDate: string;
  expectedDate: string | null;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
  note: string | null;
  rejectionReason: string | null;
  createdBy: string;
  createdAt: string;
  items: PurchaseOrderItemDto[];
}

export interface SalesOrderRequest {
  customerId: string;
  warehouseId: string;
  orderDate?: string | null;
  note?: string | null;
  items: OrderItemRequest[];
}

export interface SalesOrderSummaryDto {
  id: string;
  soNo: string;
  customerId: string;
  customerName: string;
  warehouseId: string;
  warehouseName: string;
  status: SalesOrderStatus;
  orderDate: string;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
  createdBy: string;
  createdAt: string;
}

export interface SalesOrderItemDto {
  id: string;
  productId: string;
  productSku: string;
  productName: string;
  productUnit: string;
  quantity: number;
  unitPrice: number;
  taxRatePercent: number;
  unitCostAtSale: number | null;
  lineSubtotal: number;
  lineTax: number;
  lineTotal: number;
}

export interface SalesOrderDto {
  id: string;
  soNo: string;
  customerId: string;
  customerCode: string;
  customerName: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  status: SalesOrderStatus;
  orderDate: string;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
  note: string | null;
  rejectionReason: string | null;
  createdBy: string;
  createdAt: string;
  items: SalesOrderItemDto[];
  stockWarnings: string[];
}

export type StockTransferStatus = "DRAFT" | "COMPLETED" | "CANCELLED";
export type AdjustmentReason = "DAMAGE" | "LOSS" | "COUNT_CORRECTION" | "OTHER";
export type StockAdjustmentStatus = "DRAFT" | "APPROVED" | "POSTED" | "REJECTED";
export type SalesReturnStatus = "DRAFT" | "PENDING_APPROVAL" | "APPROVED" | "REJECTED" | "RESTOCKED" | "CANCELLED";
export type PurchaseReturnStatus = "DRAFT" | "PENDING_APPROVAL" | "APPROVED" | "REJECTED" | "DISPATCHED" | "CANCELLED";

export interface StockTransferSummaryDto {
  id: string;
  transferNo: string;
  fromWarehouseId: string;
  fromWarehouseName: string;
  toWarehouseId: string;
  toWarehouseName: string;
  status: StockTransferStatus;
  completedAt: string | null;
  createdAt: string;
}

export interface StockTransferRequest {
  fromWarehouseId: string;
  toWarehouseId: string;
  note?: string | null;
  items: { productId: string; quantity: number }[];
}

export interface StockAdjustmentSummaryDto {
  id: string;
  adjustmentNo: string;
  warehouseId: string;
  warehouseName: string;
  reason: AdjustmentReason;
  status: StockAdjustmentStatus;
  createdBy: string;
  postedAt: string | null;
  createdAt: string;
}

export interface StockAdjustmentRequest {
  warehouseId: string;
  reason: AdjustmentReason;
  note?: string | null;
  items: { productId: string; quantityDelta: number }[];
}

export interface SalesReturnSummaryDto {
  id: string;
  returnNo: string;
  salesOrderId: string;
  soNo: string;
  customerId: string;
  customerName: string;
  restockWarehouseId: string;
  restockWarehouseName: string;
  status: SalesReturnStatus;
  refundTotal: number;
  createdBy: string;
  createdAt: string;
}

export interface SalesReturnRequest {
  salesOrderId: string;
  restockWarehouseId: string;
  reason?: string | null;
  items: { salesOrderItemId: string; quantity: number }[];
}

export interface PurchaseReturnSummaryDto {
  id: string;
  returnNo: string;
  purchaseOrderId: string;
  poNo: string;
  supplierId: string;
  supplierName: string;
  sourceWarehouseId: string;
  sourceWarehouseName: string;
  status: PurchaseReturnStatus;
  creditTotal: number;
  createdBy: string;
  createdAt: string;
}

export interface PurchaseReturnRequest {
  purchaseOrderId: string;
  sourceWarehouseId: string;
  reason?: string | null;
  items: { purchaseOrderItemId: string; quantity: number }[];
}

export type InvoiceType = "SALES" | "PURCHASE_BILL";
export type InvoiceStatus = "DRAFT" | "ISSUED" | "PARTIALLY_PAID" | "PAID" | "VOID";
export type PaymentDirection = "RECEIVED" | "PAID";
export type PaymentMethod = "CASH" | "BANK_TRANSFER" | "UPI" | "CARD";
export type CreditNoteType = "CUSTOMER" | "SUPPLIER";
export type CreditNoteStatus = "ISSUED" | "APPLIED" | "REFUNDED";

export interface InvoiceSummaryDto {
  id: string;
  invoiceNo: string;
  invoiceType: InvoiceType;
  partyName: string;
  supplierInvoiceNo: string | null;
  status: InvoiceStatus;
  issueDate: string;
  dueDate: string;
  overdue: boolean;
  grandTotal: number;
  amountPaid: number;
  creditApplied: number;
  balanceDue: number;
}

export interface InvoiceItemDto {
  id: string;
  productId: string | null;
  description: string;
  quantity: number;
  unitPrice: number;
  taxRatePercent: number;
  lineSubtotal: number;
  lineTax: number;
  lineTotal: number;
}

export interface PaymentDto {
  id: string;
  paymentNo: string;
  direction: PaymentDirection;
  method: PaymentMethod;
  amount: number;
  paidAt: string;
  referenceNo: string | null;
  note: string | null;
}

export interface InvoiceDto {
  id: string;
  invoiceNo: string;
  invoiceType: InvoiceType;
  salesOrderId: string | null;
  soNo: string | null;
  purchaseOrderId: string | null;
  poNo: string | null;
  customerId: string | null;
  customerName: string | null;
  supplierId: string | null;
  supplierName: string | null;
  supplierInvoiceNo: string | null;
  status: InvoiceStatus;
  issueDate: string;
  dueDate: string;
  overdue: boolean;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
  amountPaid: number;
  creditApplied: number;
  balanceDue: number;
  createdAt: string;
  items: InvoiceItemDto[];
  payments: PaymentDto[];
}

export interface CreateInvoiceRequest {
  invoiceType: InvoiceType;
  salesOrderId?: string | null;
  purchaseOrderId?: string | null;
  supplierInvoiceNo?: string | null;
  dueDate?: string | null;
  issueImmediately?: boolean;
}

export interface PaymentRequest {
  method: PaymentMethod;
  amount: number;
  referenceNo?: string | null;
  note?: string | null;
}

export interface CreditNoteDto {
  id: string;
  creditNoteNo: string;
  noteType: CreditNoteType;
  salesReturnId: string | null;
  purchaseReturnId: string | null;
  invoiceId: string | null;
  invoiceNo: string | null;
  customerId: string | null;
  customerName: string | null;
  supplierId: string | null;
  supplierName: string | null;
  amount: number;
  status: CreditNoteStatus;
  refundMethod: PaymentMethod | null;
  refundedAt: string | null;
  createdAt: string;
}

export type AlertStatus = "OPEN" | "RESOLVED";

export interface LowStockAlertDto {
  id: string;
  productId: string;
  productSku: string;
  productName: string;
  productUnit: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  status: AlertStatus;
  quantityAtTrigger: number;
  thresholdAtTrigger: number;
  suggestedReorderQty: number;
  openedAt: string;
  resolvedAt: string | null;
}

export interface NotificationDto {
  id: string;
  type: string;
  title: string;
  body: string;
  link: string | null;
  read: boolean;
  createdAt: string;
}

export interface NotificationInboxDto {
  unreadCount: number;
  items: NotificationDto[];
}

export type UserStatus = "INVITED" | "ACTIVE" | "DISABLED";

export interface UserSummaryDto {
  id: string;
  email: string;
  fullName: string;
  role: Role;
  status: UserStatus;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface InviteUserRequest {
  email: string;
  fullName: string;
  role: Role;
}

export interface InviteResponse {
  inviteId: string;
  userId: string;
  email: string;
  role: Role;
  expiresAt: string;
  inviteToken: string;
}

export interface AcceptInviteRequest {
  token: string;
  fullName: string;
  password: string;
}

export interface StockByWarehouseRow {
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  totalQuantity: number;
  totalValue: number;
}

export interface LowStockRow {
  productId: string;
  sku: string;
  productName: string;
  unit: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  quantityOnHand: number;
  lowStockThreshold: number;
  reorderQuantity: number;
  deficit: number;
}

export interface DashboardDto {
  currencyCode: string;
  totalStockValue: number;
  totalSkusInStock: number;
  openLowStockAlerts: number;
  pendingApprovalsCount: number;
  salesThisMonth: number;
  purchasesThisMonth: number;
  receivablesDue: number;
  payablesDue: number;
  overdueReceivablesCount: number;
  overduePayablesCount: number;
  stockByWarehouse: StockByWarehouseRow[];
  topLowStockItems: LowStockRow[];
}

export interface StockValuationRow {
  productId: string;
  sku: string;
  productName: string;
  unit: string;
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  quantityOnHand: number;
  avgCost: number;
  totalValue: number;
}

export interface SalesSummaryRow {
  orderId: string;
  soNo: string;
  orderDate: string;
  customerName: string;
  warehouseName: string;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
  cogsTotal: number;
  grossMargin: number;
}

export interface PurchaseSummaryRow {
  orderId: string;
  poNo: string;
  orderDate: string;
  supplierName: string;
  warehouseName: string;
  subtotal: number;
  taxTotal: number;
  grandTotal: number;
}

export interface AgingRow {
  invoiceId: string;
  invoiceNo: string;
  partyName: string;
  issueDate: string;
  dueDate: string;
  grandTotal: number;
  balanceDue: number;
  daysOverdue: number;
  bucket: string;
}

export interface ReturnsSummaryRow {
  returnType: string;
  returnId: string;
  returnNo: string;
  partnerName: string;
  warehouseName: string;
  status: string;
  amount: number;
  returnDate: string;
}

export interface AuditLogDto {
  id: string;
  userId: string | null;
  userEmail: string | null;
  userName: string | null;
  action: string;
  entityType: string;
  entityId: string;
  oldValue: string | null;
  newValue: string | null;
  ipAddress: string | null;
  createdAt: string;
}

export interface AuditLogPageDto {
  items: AuditLogDto[];
  nextCursorCreatedAt: string | null;
  nextCursorId: string | null;
  hasMore: boolean;
}

export interface TenantSettingsDto {
  id: string;
  name: string;
  slug: string;
  status: string;
  currencyCode: string;
  allowNegativeStock: boolean;
  invoiceDueDays: number;
  address: string | null;
  taxRegistrationNo: string | null;
  lowStockEmailEnabled: boolean;
  createdAt: string;
}

export interface UpdateTenantSettingsRequest {
  name: string;
  currencyCode: string;
  allowNegativeStock: boolean;
  invoiceDueDays: number;
  address?: string | null;
  taxRegistrationNo?: string | null;
  lowStockEmailEnabled: boolean;
}
