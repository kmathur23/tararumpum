"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

const links = [
  { href: "/create-trip", label: "Create Trip" },
  { href: "/itinerary/demo", label: "View Itinerary" },
  { href: "/essentials/demo", label: "Essentials" },
  { href: "/guardian/demo", label: "Trip Guardian" },
  { href: "/feedback/demo", label: "Feedback/Tokens" },
  { href: "/export/demo", label: "Export" },
];

export default function TopNav() {
  const pathname = usePathname();

  return (
    <nav className="topNav">
      <div className="brand">Trip Guardian</div>
      <div className="navLinks">
        {links.map((link) => {
          const active = pathname?.startsWith(link.href.replace("/demo", ""));
          return (
            <Link key={link.href} href={link.href} className={active ? "active" : ""}>
              {link.label}
            </Link>
          );
        })}
      </div>
    </nav>
  );
}
