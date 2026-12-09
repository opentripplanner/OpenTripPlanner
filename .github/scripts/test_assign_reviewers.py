import unittest

from assign_reviewers import rule_shares, select_reviewers

RULES = [
    {"name": "Raptor", "paths": ["raptor/*"], "reviewers": ["sigtot", "t2gran"]},
    {"name": "OSM", "paths": ["*/osm/*"], "reviewers": ["tkalvas"], "threshold": 0.5},
    {"name": "Street", "paths": ["street/*"], "reviewers": ["optionsome", "leonard"]},
]
ORGS = {"sigtot": "Entur", "t2gran": "Entur", "tkalvas": "HSL", "optionsome": "HSL"}


def file(name, lines):
    return {"filename": name, "additions": lines, "deletions": 0}


class AssignReviewersTest(unittest.TestCase):
    def test_shares_are_sorted_and_thresholded(self):
        files = [file("raptor/A.java", 30), file("street/B.java", 60), file("x/C.java", 10)]
        result = rule_shares(files, RULES, 0.3)
        self.assertEqual(["Street", "Raptor"], [r["name"] for _, r in result])
        self.assertAlmostEqual(0.6, result[0][0])

    def test_below_threshold(self):
        files = [file("raptor/A.java", 20), file("x/B.java", 80)]
        self.assertEqual([], rule_shares(files, RULES, 0.3))

    def test_rule_threshold_overrides_default(self):
        files = [file("app/osm/A.java", 40), file("x/B.java", 60)]
        self.assertEqual([], rule_shares(files, RULES, 0.3))

    def test_no_changed_lines(self):
        self.assertEqual([], rule_shares([file("raptor/A.java", 0)], RULES, 0.3))

    def test_one_reviewer_per_organization(self):
        matching = rule_shares([file("raptor/A.java", 10)], RULES, 0.3)
        self.assertEqual(["sigtot"], select_reviewers(matching, "someone", ORGS, 2))

    def test_author_is_skipped(self):
        matching = rule_shares([file("raptor/A.java", 10)], RULES, 0.3)
        self.assertEqual(["t2gran"], select_reviewers(matching, "sigtot", ORGS, 2))

    def test_max_assignees_and_unknown_login_is_own_organization(self):
        files = [file("street/A.java", 60), file("raptor/B.java", 40)]
        matching = rule_shares(files, RULES, 0.3)
        self.assertEqual(["optionsome", "leonard"], select_reviewers(matching, "x", ORGS, 2))
        self.assertEqual(["optionsome"], select_reviewers(matching, "x", ORGS, 1))

    def test_reviewers_from_several_rules(self):
        files = [file("raptor/A.java", 60), file("street/B.java", 40)]
        matching = rule_shares(files, RULES, 0.3)
        self.assertEqual(["sigtot", "optionsome"], select_reviewers(matching, "x", ORGS, 2))


if __name__ == "__main__":
    unittest.main()
