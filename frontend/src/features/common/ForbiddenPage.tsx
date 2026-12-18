import { Link } from "react-router-dom";

export function ForbiddenPage() {
  return (
    <div className="auth-shell">
      <div className="auth-card">
        <h1>403 — Access Denied</h1>
        <p className="muted">Your role does not have permission to view this page.</p>
        <Link to="/products" className="btn-primary" style={{ display: "inline-block", textDecoration: "none" }}>
          Back to Products
        </Link>
      </div>
    </div>
  );
}
