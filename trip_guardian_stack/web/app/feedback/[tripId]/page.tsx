"use client";

import { useEffect, useState } from "react";
import { getTokenBalance, redeemPremium, submitFeedback } from "../../../lib/api";
import { TokenBalance } from "../../../lib/types";

interface Props {
  params: { tripId: string };
}

export default function FeedbackPage({ params }: Props) {
  const [userId, setUserId] = useState("");
  const [rating, setRating] = useState(5);
  const [comments, setComments] = useState("Great safety recommendations.");
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState("");
  const [balance, setBalance] = useState<TokenBalance | null>(null);

  useEffect(() => {
    const uid = typeof window !== "undefined" ? localStorage.getItem("tg_user_id") || "" : "";
    if (uid) {
      setUserId(uid);
      void loadBalance(uid);
    }
  }, []);

  const loadBalance = async (uid: string) => {
    try {
      const res = await getTokenBalance(uid);
      setBalance(res);
    } catch {
      setBalance(null);
    }
  };

  const submit = async () => {
    if (!userId) {
      setMessage("Enter user id or create a trip first.");
      return;
    }
    setLoading(true);
    setMessage("");
    try {
      const res = await submitFeedback({
        trip_id: params.tripId,
        user_id: userId,
        rating,
        answers: {
          safety: "good",
          transport: "efficient",
          hotels: "good",
        },
        comments,
      });
      setMessage(`Feedback submitted. +${res.tokens_awarded} tokens. Balance: ${res.new_balance}`);
      await loadBalance(userId);
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Failed to submit feedback.");
    } finally {
      setLoading(false);
    }
  };

  const redeem = async () => {
    if (!userId) return;
    setLoading(true);
    try {
      const res = await redeemPremium(userId);
      setMessage(res.message + ` Balance: ${res.balance}`);
      await loadBalance(userId);
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Redeem failed");
    } finally {
      setLoading(false);
    }
  };

  if (params.tripId === "demo") {
    return (
      <div className="card">
        <h1>Feedback / Tokens</h1>
        <p className="muted">Open this page from a live itinerary trip to submit feedback and redeem tokens.</p>
      </div>
    );
  }

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div className="card">
        <h1>Feedback / Tokens</h1>
        <div className="grid" style={{ marginTop: 10 }}>
          <div>
            <label>User ID</label>
            <input value={userId} onChange={(e) => setUserId(e.target.value)} />
          </div>
          <div>
            <label>Rating</label>
            <input type="number" min={1} max={5} value={rating} onChange={(e) => setRating(Number(e.target.value || 1))} />
          </div>
        </div>
        <div style={{ marginTop: 10 }}>
          <label>Comments</label>
          <textarea value={comments} onChange={(e) => setComments(e.target.value)} rows={4} />
        </div>
        <div className="row" style={{ marginTop: 10 }}>
          <button onClick={submit} disabled={loading}>Submit Feedback</button>
          <button className="secondary" onClick={() => void loadBalance(userId)} disabled={!userId || loading}>Refresh Balance</button>
          <button className="secondary" onClick={redeem} disabled={!userId || loading}>Redeem Premium Trial</button>
        </div>
      </div>

      <div className="card">
        <h2>Ledger Snapshot</h2>
        {balance ? (
          <div>
            <p>Balance: <strong>{balance.balance}</strong> tokens</p>
            <p className="muted">Premium Until: {balance.premium_until ?? "Not active"}</p>
          </div>
        ) : (
          <p className="muted">No token data yet.</p>
        )}
        {message && <p className="alert ok" style={{ marginTop: 8 }}>{message}</p>}
      </div>
    </div>
  );
}
