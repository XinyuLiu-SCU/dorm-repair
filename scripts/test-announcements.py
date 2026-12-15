"""Stateful smoke checks against a local V2 demo only; creates announcement fixtures.

Set ANNOUNCEMENT_DEMO_PASSWORD and optionally *_ADMIN/STUDENT/WORKER account names.
No credentials are embedded. No work orders, roles, residences or images are edited.
Fixtures are withdrawn at the end; one expired fixture remains for expiry inspection.
"""
import datetime as dt
import json
import os
import time
import urllib.error
import urllib.request
import uuid

BASE = os.environ.get("ANNOUNCEMENT_BASE", "http://127.0.0.1:5192/api/v2")
assert BASE in ("http://127.0.0.1:5192/api/v2", "http://127.0.0.1:18081/api/v2")
PASSWORD = os.environ["ANNOUNCEMENT_DEMO_PASSWORD"]
HTTP = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def request(path, token=None, body=None, method=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(BASE + path, None if body is None else json.dumps(body).encode(), headers,
                                 method=method or ("POST" if body is not None else "GET"))
    try:
        with HTTP.open(req, timeout=25) as response:
            assert response.status == expected, (path, response.status, expected)
            return json.load(response)
    except urllib.error.HTTPError as error:
        if error.code != expected:
            raise AssertionError((path, error.code, error.read().decode())) from error
        return None


def login(name):
    return request("/auth/login", body={"username": name, "password": PASSWORD})["accessToken"]


admin = login(os.environ.get("ANNOUNCEMENT_ADMIN", "v2_business_admin"))
student = login(os.environ.get("ANNOUNCEMENT_STUDENT", "v2_preview_student"))
worker = login(os.environ.get("ANNOUNCEMENT_WORKER", "v2_preview_repairer"))
root = "/announcements"
prefix = "公告模块验证-" + uuid.uuid4().hex[:8]
ids = []


def create(**changes):
    fields = {"title": prefix, "content": "合成测试公告，不涉及真实停水停电。\n<script>alert('test')</script>",
              "category": "GUIDE", "scope": "ALL", "pinned": False}
    fields.update(changes)
    item = request(root, admin, fields)
    ids.append(item["id"])
    return item


def action(item, name, **changes):
    return request(root + "/" + item["id"] + "/" + name, admin, {"version": item["version"], **changes})


request(root + "/admin", student, expected=403)
request(root, student, {"title": "无权发布"}, expected=403)
request(root + "/admin", worker, expected=403)
request(root, expected=401)
request("/roles", admin, expected=403)
item = create()
request(root + "/" + item["id"], student, expected=404)
published = action(item, "publish")
assert request(root + "/" + item["id"], student)["status"] == "PUBLISHED"
assert request(root + "/" + item["id"], worker)["status"] == "PUBLISHED"
request(root + "/" + item["id"] + "/publish", admin, {"version": item["version"]}, expected=409)
request(root + "/" + item["id"], admin, {"version": published["version"]}, method="PUT", expected=409)
pinned = action(published, "pin", pinned=True)
assert request(root + "?size=1", student)["items"][0]["id"] == item["id"]
withdrawn = action(pinned, "withdraw")
request(root + "/" + item["id"], student, expected=404)
edited = request(root + "/" + item["id"], admin, {"version": withdrawn["version"], "title": prefix + "已修改",
    "content": "撤下后编辑成功", "category": "SERVICE", "scope": "ALL", "pinned": False}, method="PUT")
assert edited["title"].endswith("已修改")
request(root, admin, {"title": "", "content": "x", "category": "GUIDE", "scope": "ALL"}, expected=400)
request(root + "/admin?size=0", admin, expected=400)
locations = request(root + "/locations", admin)
# Test every enabled building against actual current residence membership.
me = request("/auth/me", student)
residents = request("/residencies?size=100", admin)["items"]
my_rooms = {str(r["roomId"]) for r in residents if str(r["userId"]) == me["id"] and r["current"]}
rooms = request("/catalog/admin/rooms?size=100", admin)["items"]
floors = request("/catalog/admin/floors?size=100", admin)["items"]
floor_building = {str(f["id"]): str(f["buildingId"]) for f in floors}
my_buildings = {floor_building[str(r["floorId"])] for r in rooms if str(r["id"]) in my_rooms}
for building in locations["buildings"]:
    scoped = action(create(scope="BUILDING", campusId=building["campusId"], buildingId=building["id"]), "publish")
    request(root + "/" + scoped["id"], student, expected=200 if building["id"] in my_buildings else 404)
    action(scoped, "withdraw")
# Expiry is enforced on both list and detail, without a scheduler.
expires = (dt.datetime.now(dt.timezone.utc) + dt.timedelta(seconds=3)).isoformat()
expiring = action(create(expiresAt=expires), "publish")
time.sleep(3.2)
request(root + "/" + expiring["id"], student, expected=404)
assert request(root + "/" + expiring["id"], admin)["effectiveStatus"] == "EXPIRED"
feed = request(root + "?size=100", student)
assert all(i["id"] not in ids for i in feed["items"])
matches = request(root + "/admin?keyword=" + urllib.parse.quote(prefix), admin)
assert matches["total"] == len(ids)
print(json.dumps({"passed": True, "announcementFixtures": ids, "scopeBuildingsChecked": len(locations["buildings"]),
                  "checks": ["authentication", "role isolation", "draft privacy", "publish", "pin", "withdraw", "edit guard",
                             "optimistic conflict", "building scope", "expiry list/detail", "title search", "pagination validation"]}))
