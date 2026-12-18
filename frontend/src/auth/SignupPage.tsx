import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { extractErrorMessage } from "../api/client";
import { useAuth } from "./AuthContext";

const signupSchema = z.object({
  companyName: z.string().min(2, "Company name is required").max(200),
  currencyCode: z.string().regex(/^[A-Za-z]{3}$/, "Use a 3-letter currency code (e.g. INR, USD)"),
  fullName: z.string().min(2, "Your name is required").max(200),
  email: z.string().email("Enter a valid email"),
  password: z.string().min(8, "Password must be at least 8 characters").max(100),
});

type SignupForm = z.infer<typeof signupSchema>;

export function SignupPage() {
  const { signup } = useAuth();
  const navigate = useNavigate();
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<SignupForm>({
    resolver: zodResolver(signupSchema),
    defaultValues: { currencyCode: "INR" },
  });

  const onSubmit = async (values: SignupForm) => {
    setServerError(null);
    try {
      await signup({ ...values, currencyCode: values.currencyCode.toUpperCase() });
      navigate("/dashboard", { replace: true });
    } catch (err) {
      setServerError(extractErrorMessage(err));
    }
  };

  return (
    <div className="auth-shell">
      <div className="auth-card">
        <div className="brand-mark">Boxaro</div>
        <h1>Create company workspace</h1>
        <p className="muted">Creates your tenant and Owner account</p>
        {serverError && <div className="alert-error">{serverError}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <label className="field">
            <span>Company name</span>
            <input type="text" {...register("companyName")} />
            {errors.companyName && <small className="field-error">{errors.companyName.message}</small>}
          </label>
          <label className="field">
            <span>Currency code</span>
            <input type="text" maxLength={3} {...register("currencyCode")} />
            {errors.currencyCode && <small className="field-error">{errors.currencyCode.message}</small>}
          </label>
          <label className="field">
            <span>Full name</span>
            <input type="text" {...register("fullName")} />
            {errors.fullName && <small className="field-error">{errors.fullName.message}</small>}
          </label>
          <label className="field">
            <span>Work email</span>
            <input type="email" {...register("email")} />
            {errors.email && <small className="field-error">{errors.email.message}</small>}
          </label>
          <label className="field">
            <span>Password</span>
            <input type="password" {...register("password")} />
            {errors.password && <small className="field-error">{errors.password.message}</small>}
          </label>
          <button type="submit" className="btn-primary" disabled={isSubmitting}>
            {isSubmitting ? "Creating workspace..." : "Create workspace"}
          </button>
        </form>
        <p className="auth-footer">
          Already registered? <Link to="/login">Sign in</Link>
        </p>
      </div>
    </div>
  );
}
