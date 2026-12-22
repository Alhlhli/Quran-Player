"""Live mobile smoke test. Run with Python, Playwright and Chrome installed."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread

from playwright.sync_api import expect, sync_playwright


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


def swipe(page, down=False, left=False):
    # Finish the previous fling before synthesizing a separate gesture.
    page.wait_for_timeout(350)
    client = page.context.new_cdp_session(page)
    try:
        for kind, x in [('touchStart', 60), ('touchMove', 140), ('touchMove', 260), ('touchEnd', 0)]:
            points = [dict(x=300, y=x-40) if down else dict(x=320-x if left else x, y=340)] if x else []
            client.send('Input.dispatchTouchEvent', {'type': kind, 'touchPoints': points})
            page.wait_for_timeout(50)
    finally:
        client.detach()


def check(browser, url):
    page = browser.new_page(viewport={'width': 390, 'height': 844}, is_mobile=True,
                            has_touch=True, service_workers='block', reduced_motion='reduce')
    errors = []
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.add_init_script("localStorage.setItem('introSeen','1'); localStorage.setItem('autoPlayOnChange','0')")
    page.goto(url, wait_until='domcontentloaded')
    leaves = page.locator('#qpTextWrap .leaf')
    expect(leaves).to_have_count(1, timeout=45000)
    first = int(leaves.get_attribute('data-page'))
    assert page.locator('#qpBody').bounding_box()['height'] >= 790
    swipe(page, down=True)
    expect(page.locator('#readingSheet')).to_be_visible()
    page.tap('#readingAwake')
    expect(page.locator('#awakeStatus')).to_have_text('مفعّل أثناء القراءة')
    page.locator('#readingDim').fill('45')
    page.select_option('#readingTap', 'tools')
    page.tap('#readingSwipe')
    page.keyboard.press('Escape')
    expect(page.locator('#readingShade')).to_have_css('opacity', '0.45')
    leaves.tap()
    expect(page.locator('#bookNav')).to_be_visible()
    page.tap('#qpCornerToggleBtn')
    swipe(page)
    assert int(page.input_value('#bookPage')) == first
    page.tap('#readingMenu')
    page.tap('#readingSwipe')
    page.select_option('#readingTap', 'none')
    page.tap('#readingDone')
    leaves.tap()
    expect(page.locator('#bookNav')).to_be_hidden()
    swipe(page)
    expect(leaves).to_have_attribute('data-page', str(first+1), timeout=20000)
    swipe(page, left=True)
    expect(leaves).to_have_attribute('data-page', str(first), timeout=20000)
    page.set_viewport_size({'width': 844, 'height': 390})
    expect(leaves).to_have_count(2, timeout=20000)
    pair = first - (first-1)%2
    swipe(page)
    expect(leaves.first).to_have_attribute('data-page', str(pair+2), timeout=20000)
    swipe(page, left=True)
    expect(leaves.first).to_have_attribute('data-page', str(pair), timeout=20000)
    page.set_viewport_size({'width': 320, 'height': 568})
    expect(leaves).to_have_count(1, timeout=20000)
    page.tap('#qpClose')
    expect(page.locator('#readingShade')).to_have_css('opacity', '0')
    expect(page.locator('#awakeStatus')).to_be_empty()
    page.once('dialog', lambda dialog: dialog.accept('اختبار'))
    page.locator('#bmBtn').click()
    expect(page.locator('#bmList')).to_be_hidden()
    page.locator('#bmHeader').click()
    expect(page.locator('#bmList')).to_contain_text('اختبار')
    page.locator('#bmHeader').click()
    expect(page.locator('#bmList')).to_be_hidden()
    assert not errors, errors
    browser.close()


if __name__ == '__main__':
    root = Path(__file__).resolve().parents[1]
    with ThreadingHTTPServer(('127.0.0.1', 0), partial(Handler, directory=root)) as server:
        Thread(target=server.serve_forever, daemon=True).start()
        try:
            with sync_playwright() as driver:
                check(driver.chromium.launch(channel='chrome'), f'http://127.0.0.1:{server.server_port}')
            print('Mobile reader passed')
        finally:
            server.shutdown()
