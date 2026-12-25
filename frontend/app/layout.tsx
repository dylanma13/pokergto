import "@fontsource-variable/manrope";
import "@fontsource-variable/space-grotesk";
import "./style.css";
export const metadata = {
  title: "RiverLab • Poker trainer",
  description: "No-limit Hold’em practice and hand analysis.",
};
export default function Layout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
