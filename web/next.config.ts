import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  devIndicators: false,
  experimental: {
    instantInsights: { validationLevel: "manual-warning" },
  },
};

export default nextConfig;
