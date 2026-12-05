import unittest
from release import plan
BASE_SHA = "a"*40
NEW_SHA = "b"*40
def release(tag, code, sha=BASE_SHA, **kw):
    return dict(tag_name=tag, body=f"<!-- battery-version-code: {code} -->", target_commitish=sha, **kw)

class ReleasePlanTest(unittest.TestCase):
    def test_first_release(self):
        self.assertEqual(plan([[]],"0.3.0",3,NEW_SHA)["tag"],"v0.3.0")
    def test_bump(self):
        p=plan([[release("v0.3.0",3)]],"0.3.0",3,NEW_SHA)
        self.assertEqual((p["tag"],p["code"],p["previous"]),("v0.3.1",4,"v0.3.0"))
    def test_numbering_after_multiple_pages_and_draft(self):
        p=plan([[release("v0.3.10",11,draft=True)],[release("v0.3.7",9),release("v0.3.9",12)]],"0.3.0",3,NEW_SHA)
        self.assertEqual((p["tag"],p["code"]),("v0.3.11",13))
    def test_idempotence(self):
        self.assertIsNone(plan([[release("v0.3.0",3)]],"0.3.0",3,BASE_SHA))
    def test_idempotence_using_notes(self):
        rel=release("v0.3.0",3)
        rel["body"]+=f"\n<!-- battery-source-sha: {NEW_SHA} -->"
        self.assertIsNone(plan([[rel]],"0.3.0",3,NEW_SHA))
    def test_missing_code(self):
        with self.assertRaises(ValueError):
            plan([[dict(tag_name="v0.3.0")]],"0.3.0",3,NEW_SHA)

if __name__ == "__main__": unittest.main()
