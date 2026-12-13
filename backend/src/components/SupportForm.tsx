"use client";

import { useState, type FormEvent } from "react";

interface SubmitState {
  status: "idle" | "submitting" | "success" | "error";
  message?: string;
  ticketId?: string;
}

export function SupportForm() {
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");
  const [appVersion, setAppVersion] = useState("");
  const [deviceModel, setDeviceModel] = useState("");
  const [website, setWebsite] = useState(""); // honeypot
  const [state, setState] = useState<SubmitState>({ status: "idle" });

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setState({ status: "submitting" });

    try {
      const response = await fetch("/api/v1/support", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name,
          email,
          subject,
          message,
          appVersion: appVersion.trim() || undefined,
          deviceModel: deviceModel.trim() || undefined,
          website,
        }),
      });

      const data = (await response.json()) as {
        ok?: boolean;
        ticketId?: string;
        message?: string;
        error?: { message?: string };
      };

      if (!response.ok) {
        setState({
          status: "error",
          message:
            data.error?.message ||
            "Unable to submit your support request. Please check your inputs.",
        });
        return;
      }

      setState({
        status: "success",
        message: data.message || "Your message has been received.",
        ticketId: data.ticketId,
      });
      setName("");
      setEmail("");
      setSubject("");
      setMessage("");
      setAppVersion("");
      setDeviceModel("");
      setWebsite("");
    } catch {
      setState({
        status: "error",
        message: "Network error while sending message. Please try again.",
      });
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5" noValidate>
      {/* Honeypot field hidden from assistive tech and human users */}
      <div className="hidden" aria-hidden="true">
        <label htmlFor="support-website">Website</label>
        <input
          id="support-website"
          name="website"
          type="text"
          tabIndex={-1}
          autoComplete="off"
          value={website}
          onChange={(e) => setWebsite(e.target.value)}
        />
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div>
          <label
            htmlFor="support-name"
            className="mb-1.5 block text-sm font-medium text-slate-200"
          >
            Name <span className="text-electric-light">*</span>
          </label>
          <input
            id="support-name"
            name="name"
            type="text"
            required
            minLength={2}
            maxLength={100}
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="Alex Rivera"
            className="w-full rounded-xl border border-white/15 bg-obsidian-light/80 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-electric-light focus:outline-none focus:ring-2 focus:ring-electric/40"
          />
        </div>

        <div>
          <label
            htmlFor="support-email"
            className="mb-1.5 block text-sm font-medium text-slate-200"
          >
            Email <span className="text-electric-light">*</span>
          </label>
          <input
            id="support-email"
            name="email"
            type="email"
            required
            maxLength={200}
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="you@example.com"
            className="w-full rounded-xl border border-white/15 bg-obsidian-light/80 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-electric-light focus:outline-none focus:ring-2 focus:ring-electric/40"
          />
        </div>
      </div>

      <div>
        <label
          htmlFor="support-subject"
          className="mb-1.5 block text-sm font-medium text-slate-200"
        >
          Subject <span className="text-electric-light">*</span>
        </label>
        <input
          id="support-subject"
          name="subject"
          type="text"
          required
          minLength={3}
          maxLength={160}
          value={subject}
          onChange={(e) => setSubject(e.target.value)}
          placeholder="Accessibility service setup on Android 14"
          className="w-full rounded-xl border border-white/15 bg-obsidian-light/80 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-electric-light focus:outline-none focus:ring-2 focus:ring-electric/40"
        />
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div>
          <label
            htmlFor="support-app-version"
            className="mb-1.5 block text-sm font-medium text-slate-300"
          >
            App Version (optional)
          </label>
          <input
            id="support-app-version"
            name="appVersion"
            type="text"
            maxLength={40}
            value={appVersion}
            onChange={(e) => setAppVersion(e.target.value)}
            placeholder="v1.0.0-beta"
            className="w-full rounded-xl border border-white/15 bg-obsidian-light/80 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-electric-light focus:outline-none focus:ring-2 focus:ring-electric/40"
          />
        </div>

        <div>
          <label
            htmlFor="support-device"
            className="mb-1.5 block text-sm font-medium text-slate-300"
          >
            Device &amp; Android Version (optional)
          </label>
          <input
            id="support-device"
            name="deviceModel"
            type="text"
            maxLength={80}
            value={deviceModel}
            onChange={(e) => setDeviceModel(e.target.value)}
            placeholder="Pixel 8, Android 15"
            className="w-full rounded-xl border border-white/15 bg-obsidian-light/80 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-electric-light focus:outline-none focus:ring-2 focus:ring-electric/40"
          />
        </div>
      </div>

      <div>
        <label
          htmlFor="support-message"
          className="mb-1.5 block text-sm font-medium text-slate-200"
        >
          Message <span className="text-electric-light">*</span>
        </label>
        <textarea
          id="support-message"
          name="message"
          rows={5}
          required
          minLength={10}
          maxLength={4000}
          value={message}
          onChange={(e) => setMessage(e.target.value)}
          placeholder="Describe what happened, steps to reproduce, or your question..."
          className="w-full rounded-xl border border-white/15 bg-obsidian-light/80 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:border-electric-light focus:outline-none focus:ring-2 focus:ring-electric/40"
        />
      </div>

      {state.status === "error" && (
        <div
          role="alert"
          className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200"
        >
          {state.message}
        </div>
      )}

      {state.status === "success" && (
        <div
          role="status"
          className="rounded-xl border border-emerald-500/40 bg-emerald-950/40 px-4 py-3 text-sm text-emerald-200"
        >
          <p className="font-medium">{state.message}</p>
          {state.ticketId && (
            <p className="mt-1 text-xs text-emerald-300/80">
              Reference ID: <code className="font-mono">{state.ticketId}</code>
            </p>
          )}
        </div>
      )}

      <button
        type="submit"
        disabled={state.status === "submitting"}
        className="btn-primary w-full disabled:cursor-not-allowed disabled:opacity-60 sm:w-auto"
      >
        {state.status === "submitting" ? "Sending..." : "Send Support Request"}
      </button>
    </form>
  );
}
