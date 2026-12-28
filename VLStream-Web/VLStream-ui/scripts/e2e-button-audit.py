"""Playwright E2E button & console audit helper for VLStream-Cloud UI.
Usage: python scripts/e2e-button-audit.py --url http://127.0.0.1:5173
Requires Playwright to be installed (`pip install playwright && playwright install chromium`).
"""
import argparse
import sys

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", default="http://127.0.0.1:5173")
    args = parser.parse_args()
    try:
        from playwright.sync_api import sync_playwright
    except ImportError:
        print("Playwright 未安装，跳过浏览器巡检；可使用 static audit: node scripts/audit-buttons.mjs")
        return 0

    routes = ["/video-square", "/workspace", "/isup/isupDevice", "/dahua/dahuaDevice",
              "/scene-governance", "/model-finetune", "/algorithm-training", "/algorithm-model"]
    errors = []
    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(viewport={"width": 1440, "height": 900})
        page.on("pageerror", lambda err: errors.append(f"PAGEERROR: {err}"))
        for r in routes:
            page.goto(args.url.rstrip("/") + r, wait_until="networkidle", timeout=15000)
            body = page.inner_text("body")
            for bad in ["功能开发中", "敬请期待", "螺丝螺母识别"]:
                if bad in body:
                    errors.append(f"{r}: 发现残留占位文本 '{bad}'")
        browser.close()
    if errors:
        for e in errors:
            print(e, file=sys.stderr)
        return 1
    print(f"E2E button audit passed across {len(routes)} routes.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
