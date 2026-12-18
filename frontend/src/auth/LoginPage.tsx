import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { extractErrorMessage } from "../api/client";
import { useAuth } from "./AuthContext";

const loginSchema = z.object({
  email: z.string().email("Enter a valid email"),
  password: z.string().min(1, "Password is required"),
});

type LoginForm = z.infer<typeof loginSchema>;

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<LoginForm>({ resolver: zodResolver(loginSchema) });

  const onSubmit = async (values: LoginForm) => {
    setServerError(null);
    try {
      await login(values.email, values.password);
      navigate("/dashboard", { replace: true });
    } catch (err) {
      setServerError(extractErrorMessage(err));
    }
  };

  return (
    <div className="auth-shell">
      <div className="auth-card">
        <div className="brand-mark">Boxaro</div>
        <h1>Sign in</h1>
        <p className="muted">Multi-tenant inventory and order management</p>
        {serverError && <div className="alert-error">{serverError}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <label className="field">
            <span>Email</span>
            <input type="email" autoComplete="email" {...register("email")} />
            {errors.email && <small className="field-error">{errors.email.message}</small>}
          </label>
          <label className="field">
            <span>Password</span>
            <input type="password" autoComplete="current-password" {...register("password")} />
            {errors.password && <small className="field-error">{errors.password.message}</small>}
          </label>
          <button type="submit" className="btn-primary" disabled={isSubmitting}>
            {isSubmitting ? "Signing in..." : "Sign in"}
          </button>
        </form>
        <p className="auth-footer">
          New company? <Link to="/signup">Create a tenant account</Link>
        </p>
      </div>
    </div>
  );
}
