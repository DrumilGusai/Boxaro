import { Navigate, Route, Routes } from "react-router-dom";
import type { Role } from "../api/types";
import { AcceptInvitePage } from "../auth/AcceptInvitePage";
import { LoginPage } from "../auth/LoginPage";
import { RequireAuth, RequireRole } from "../auth/RequireRole";
import { SignupPage } from "../auth/SignupPage";
import { AppLayout } from "../components/AppLayout";
import { AuditLogPage } from "../features/admin/AuditLogPage";
import { TenantSettingsPage } from "../features/admin/TenantSettingsPage";
import { UsersPage } from "../features/admin/UsersPage";
import { AlertsPage } from "../features/alerts/AlertsPage";
import { CreditNotesPage } from "../features/billing/CreditNotesPage";
import { InvoicesPage } from "../features/billing/InvoicesPage";
import { CategoriesPage } from "../features/categories/CategoriesPage";
import { ForbiddenPage } from "../features/common/ForbiddenPage";
import { CustomersPage } from "../features/customers/CustomersPage";
import { DashboardPage } from "../features/dashboard/DashboardPage";
import { NotificationsPage } from "../features/notifications/NotificationsPage";
import { ApprovalInboxPage } from "../features/orders/ApprovalInboxPage";
import { PurchaseOrdersPage } from "../features/orders/PurchaseOrdersPage";
import { SalesOrdersPage } from "../features/orders/SalesOrdersPage";
import { ProductsPage } from "../features/products/ProductsPage";
import { ReportsPage } from "../features/reports/ReportsPage";
import { ReturnsPage } from "../features/returns/ReturnsPage";
import { StockAdjustmentsPage } from "../features/stock/StockAdjustmentsPage";
import { StockLedgerPage } from "../features/stock/StockLedgerPage";
import { StockLevelsPage } from "../features/stock/StockLevelsPage";
import { StockTransfersPage } from "../features/stock/StockTransfersPage";
import { SuppliersPage } from "../features/suppliers/SuppliersPage";
import { TaxRatesPage } from "../features/tax-rates/TaxRatesPage";
import { WarehousesPage } from "../features/warehouses/WarehousesPage";

const ALL_TENANT_ROLES: Role[] = [
  "OWNER",
  "ADMIN",
  "WAREHOUSE_MANAGER",
  "WAREHOUSE_STAFF",
  "PURCHASE_OFFICER",
  "SALES_OFFICER",
  "ACCOUNTANT",
  "VIEWER",
];

const NO_WH_STAFF_ROLES: Role[] = [
  "OWNER",
  "ADMIN",
  "WAREHOUSE_MANAGER",
  "PURCHASE_OFFICER",
  "SALES_OFFICER",
  "ACCOUNTANT",
  "VIEWER",
];

export function AppRouter() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/signup" element={<SignupPage />} />
      <Route path="/accept-invite" element={<AcceptInvitePage />} />
      <Route path="/403" element={<ForbiddenPage />} />

      <Route
        path="/"
        element={
          <RequireAuth>
            <AppLayout />
          </RequireAuth>
        }
      >
        <Route index element={<Navigate to="/dashboard" replace />} />
        <Route
          path="dashboard"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <DashboardPage />
            </RequireRole>
          }
        />
        <Route
          path="reports"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <ReportsPage />
            </RequireRole>
          }
        />
        <Route
          path="products"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <ProductsPage />
            </RequireRole>
          }
        />
        <Route
          path="categories"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <CategoriesPage />
            </RequireRole>
          }
        />
        <Route
          path="tax-rates"
          element={
            <RequireRole roles={NO_WH_STAFF_ROLES}>
              <TaxRatesPage />
            </RequireRole>
          }
        />
        <Route
          path="suppliers"
          element={
            <RequireRole roles={NO_WH_STAFF_ROLES}>
              <SuppliersPage />
            </RequireRole>
          }
        />
        <Route
          path="customers"
          element={
            <RequireRole roles={NO_WH_STAFF_ROLES}>
              <CustomersPage />
            </RequireRole>
          }
        />
        <Route
          path="warehouses"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <WarehousesPage />
            </RequireRole>
          }
        />
        <Route
          path="stock"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <StockLevelsPage />
            </RequireRole>
          }
        />
        <Route
          path="stock/ledger"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <StockLedgerPage />
            </RequireRole>
          }
        />
        <Route
          path="purchase-orders"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <PurchaseOrdersPage />
            </RequireRole>
          }
        />
        <Route
          path="sales-orders"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <SalesOrdersPage />
            </RequireRole>
          }
        />
        <Route
          path="approvals"
          element={
            <RequireRole roles={["OWNER", "ADMIN"]}>
              <ApprovalInboxPage />
            </RequireRole>
          }
        />
        <Route
          path="stock/transfers"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <StockTransfersPage />
            </RequireRole>
          }
        />
        <Route
          path="stock/adjustments"
          element={
            <RequireRole roles={["OWNER", "ADMIN", "WAREHOUSE_MANAGER", "ACCOUNTANT", "VIEWER"]}>
              <StockAdjustmentsPage />
            </RequireRole>
          }
        />
        <Route
          path="returns"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <ReturnsPage />
            </RequireRole>
          }
        />
        <Route
          path="invoices"
          element={
            <RequireRole roles={NO_WH_STAFF_ROLES}>
              <InvoicesPage />
            </RequireRole>
          }
        />
        <Route
          path="credit-notes"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <CreditNotesPage />
            </RequireRole>
          }
        />
        <Route
          path="alerts"
          element={
            <RequireRole roles={["OWNER", "ADMIN", "WAREHOUSE_MANAGER", "PURCHASE_OFFICER", "VIEWER"]}>
              <AlertsPage />
            </RequireRole>
          }
        />
        <Route
          path="notifications"
          element={
            <RequireRole roles={ALL_TENANT_ROLES}>
              <NotificationsPage />
            </RequireRole>
          }
        />
        <Route
          path="users"
          element={
            <RequireRole roles={["OWNER", "ADMIN"]}>
              <UsersPage />
            </RequireRole>
          }
        />
        <Route
          path="audit-logs"
          element={
            <RequireRole roles={["OWNER", "ADMIN", "ACCOUNTANT"]}>
              <AuditLogPage />
            </RequireRole>
          }
        />
        <Route
          path="settings"
          element={
            <RequireRole roles={["OWNER", "ADMIN"]}>
              <TenantSettingsPage />
            </RequireRole>
          }
        />
      </Route>

      <Route path="*" element={<Navigate to="/dashboard" replace />} />
    </Routes>
  );
}
