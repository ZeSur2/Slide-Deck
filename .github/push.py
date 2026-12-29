import json, os
from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession
info = json.loads(os.environ["FCM_KEY"])
creds = service_account.Credentials.from_service_account_info(info, scopes=["https://www.googleapis.com/auth/firebase.messaging"])
data = {k: os.environ.get(k.upper(), "")[:200] for k in ("repo", "run", "title", "status")}
body = {"message": {"topic": "builds", "data": data, "android": {"priority": "HIGH"}}}
AuthorizedSession(creds).post(f"https://fcm.googleapis.com/v1/projects/{info['project_id']}/messages:send", json=body).raise_for_status()
