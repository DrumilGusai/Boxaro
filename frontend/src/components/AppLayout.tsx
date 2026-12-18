import { NavLink, Outlet, useNavigate } from "react-router-dom";
import type { Role } from "../api/types";
import { useAuth } from "../auth/AuthContext";

interface NavItem {
  to: string;
  label: string;
  roles: Role[];
}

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

const NAV_ITEMS: NavItem[] = [
  { to: "/approvals", label: "Approval Inbox", roles: ["OWNER", "ADMIN"] },
  { to: "/purchase-orders", label: "Purchase Orders", roles: ALL_TENANT_ROLES },
  { to: "/sales-orders", label: "Sales Orders", roles: ALL_TENANT_ROLES },
  { to: "/returns", label: "Returns", roles: ALL_TENANT_ROLES },
  { to: "/invoices", label: "Invoices & Bills", roles: NO_WH_STAFF_ROLES },
  { to: "/credit-notes", label: "Credit Notes", roles: ALL_TENANT_ROLES },
  { to: "/stock", label: "Stock Levels", roles: ALL_TENANT_ROLES },
  { to: "/stock/transfers", label: "Stock Transfers", roles: ALL_TENANT_ROLES },
  { to: "/stock/adjustments", label: "Stock Adjustments", roles: ["OWNER", "ADMIN", "WAREHOUSE_MANAGER", "ACCOUNTANT", "VIEWER"] },
  { to: "/stock/ledger", label: "Stock Ledger", roles: ALL_TENANT_ROLES },
  { to: "/products", label: "Products", roles: ALL_TENANT_ROLES },
  { to: "/categories", label: "Categories", roles: ALL_TENANT_ROLES },
  { to: "/tax-rates", label: "Tax Rates", roles: NO_WH_STAFF_ROLES },
  { to: "/suppliers", label: "Suppliers", roles: NO_WH_STAFF_ROLES },
  { to: "/customers", label: "Customers", roles: NO_WH_STAFF_ROLES },
  { to: "/warehouses", label: "Warehouses", roles: ALL_TENANT_ROLES },
];

export function AppLayout() {
  const { user, logout, hasRole } = useAuth();
  const navigate = useNavigate();

  const handleLogout = async () => {
    await logout();
    navigate("/login", { replace: true });
  };

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="sidebar-brand">
          <span className="brand-mark">Boxaro</span>
          <span className="brand-sub">Master Data</span>
        </div>
        <nav className="sidebar-nav">
          {NAV_ITEMS.filter((item) => hasRole(...item.roles)).map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) => `nav-link ${isActive ? "nav-link-active" : ""}`}
            >
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer">
          {user && (
            <div className="user-card">
              <div className="user-name">{user.fullName}</div>
              <div className="user-role">{user.role.replace("_", " ")}</div>
            </div>
          )}
          <button type="button" className="btn-secondary btn-full" onClick={handleLogout}>
            Sign out
          </button>
        </div>
      </aside>
      <main className="main-content">
        <Outlet />
      </main>
    </div>
  );
}
