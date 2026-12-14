import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { BillingPage } from "@/pages/admin/billing/BillingPage";

const billingMocks = vi.hoisted(() => ({
  listPlans: vi.fn(),
  getActiveSubscription: vi.fn(),
  listBills: vi.fn(),
  createOrder: vi.fn(),
  getOrderStatus: vi.fn()
}));

vi.mock("@/services/billingService", () => ({
  listPlans: billingMocks.listPlans,
  getActiveSubscription: billingMocks.getActiveSubscription,
  listBills: billingMocks.listBills,
  createOrder: billingMocks.createOrder,
  getOrderStatus: billingMocks.getOrderStatus
}));

vi.mock("sonner", () => ({
  toast: {
    error: vi.fn(),
    success: vi.fn()
  }
}));

describe("BillingPage error semantics", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    billingMocks.listPlans.mockResolvedValue([]);
    billingMocks.getActiveSubscription.mockResolvedValue(null);
    billingMocks.listBills.mockResolvedValue([]);
  });

  it("shows a disabled-feature message for 403 and keeps retry available", async () => {
    billingMocks.listPlans.mockRejectedValueOnce({ response: { status: 403 } });
    billingMocks.getActiveSubscription.mockRejectedValueOnce({ response: { status: 403 } });
    billingMocks.getActiveSubscription.mockResolvedValueOnce(null);
    billingMocks.listPlans.mockResolvedValueOnce([]);

    render(<BillingPage />);

    expect(await screen.findByText(/套餐加载被拒绝（403）/)).toBeInTheDocument();
    expect(await screen.findByText(/订阅信息加载被拒绝（403）/)).toBeInTheDocument();
    expect(screen.queryByText("暂无可用套餐")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "重试加载套餐" }));
    await waitFor(() => {
      expect(billingMocks.listPlans).toHaveBeenCalledTimes(2);
    });
    expect(await screen.findByText("暂无可用套餐")).toBeInTheDocument();
  });

  it("shows service errors for 500 instead of empty states and retries bills on demand", async () => {
    billingMocks.listBills.mockRejectedValueOnce(new Error("服务暂时不可用"));
    billingMocks.listBills.mockResolvedValueOnce([
      {
        billNo: "BILL-1",
        billPeriod: "2026-12",
        totalAmount: 10,
        status: "GENERATED",
        generatedAt: "2026-12-01T00:00:00Z"
      }
    ]);

    render(<BillingPage />);

    await waitFor(() => {
      expect(billingMocks.getActiveSubscription).toHaveBeenCalled();
    });
    fireEvent.click(screen.getByRole("tab", { name: "账单历史" }));

    expect(await screen.findByText(/账单加载失败：服务暂时不可用/)).toBeInTheDocument();
    expect(screen.queryByText("暂无账单记录")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "重试加载账单" }));
    expect(await screen.findByText("BILL-1")).toBeInTheDocument();
  });

  it("renders empty states only when requests genuinely return empty data", async () => {
    render(<BillingPage />);

    expect(await screen.findByText("暂无可用套餐")).toBeInTheDocument();
    expect(await screen.findByText("暂无有效订阅，请选择一个套餐开始使用")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab", { name: "账单历史" }));
    expect(await screen.findByText("暂无账单记录")).toBeInTheDocument();
  });
});
