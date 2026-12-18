import { useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { extractErrorMessage } from "../api/client";
import { useAuth } from "./AuthContext";

const acceptSchema = z.object({
  token: z.string().min(10, "Invite token is required"),
  fullName: z.string().min(2, "Your name is required").max(200),
  password: z.string().min(8, "Password must be at least 8 characters").max(100),
});

type AcceptForm = z.infer<typeof acceptSchema>;

export function AcceptInvitePage() {
  const { acceptInvite } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [serverError, setServerError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<AcceptForm>({
    resolver: zodResolver(acceptSchema),
    defaultValues: { token: searchParams.get("token") ?? "" },
  });

  const onSubmit = async (values: AcceptForm) => {
    setServerError(null);
    try {
      await acceptInvite(values);
      navigate("/dashboard", { replace: true });
    } catch (err) {
      setServerError(extractErrorMessage(err));
    }
  };

  return (
    <div className="auth-shell">
      <div className="auth-card">
        <div className="brand-mark">Boxaro</div>
        <h1>Accept workspace invite</h1>
        <p className="muted">Set your name and password to activate your account</p>
        {serverError && <div className="alert-error">{serverError}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <label className="field">
            <span>Invite token</span>
            <input type="text" {...register("token")} />
            {errors.token && <small className="field-error">{errors.token.message}</small>}
          </label>
          <label className="field">
            <span>Full name</span>
            <input type="text" autoComplete="name" {...register("fullName")} />
            {errors.fullName && <small className="field-error">{errors.fullName.message}</small>}
          </label>
          <label className="field">
            <span>Password</span>
            <input type="password" autoComplete="new-password" {...register("password")} />
            {errors.password && <small className="field-error">{errors.password.message}</small>}
          </label>
          <button type="submit" className="btn-primary" disabled={isSubmitting}>
            {isSubmitting ? "Activating..." : "Activate Account"}
          </button>
        </form>
        <p className="auth-footer">
          Already activated? <Link to="/login">Sign in</Link>
        </p>
      </div>
    </div>
  );
}
