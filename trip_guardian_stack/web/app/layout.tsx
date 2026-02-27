import "./globals.css";
import { ReactNode } from "react";
import TopNav from "../components/TopNav";

export const metadata = {
  title: "Trip Guardian",
  description: "AI-assisted itinerary planner with deterministic core and guardian replans",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en">
      <body>
        <TopNav />
        <main className="container">{children}</main>
      </body>
    </html>
  );
}
