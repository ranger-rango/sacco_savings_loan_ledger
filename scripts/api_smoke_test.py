#!/usr/bin/env python3
"""
End-to-end test of every REST endpoint against a running server and database.

Prerequisites
  * the server is running (Main.java), default base URL http://localhost:9090/api (override with BASE_URL)
  * a staff user exists: run sql_queries/test_seed.sql, or set TELLER_EMPLOYEE_NO / TELLER_ROLE
  * the ProcessLoans job is running (it starts with Main), so PENDING loans get decided within a few seconds

Creates fresh members on every run (random national IDs / phones), so it can be re-run against the same database.
Usage: python3 scripts/api_smoke_test.py
"""
import json
import os
import random
import sys
import time
import urllib.error
import urllib.request
import uuid
from decimal import Decimal

BASE_URL = os.environ.get("BASE_URL", "http://localhost:9090/api")
STAFF = {"employee_no": int(os.environ.get("TELLER_EMPLOYEE_NO", "9001")),
         "employee_role": os.environ.get("TELLER_ROLE", "TELLER")}

passed, failed = 0, []


def call(path, body, raw=None):
    data = raw if raw is not None else json.dumps(body).encode()
    req = urllib.request.Request(BASE_URL + path, data=data, method="POST",
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            status, ctype, payload = resp.status, resp.headers.get("Content-Type", ""), resp.read()
    except urllib.error.HTTPError as e:
        status, ctype, payload = e.code, e.headers.get("Content-Type", ""), e.read()
    if "json" in ctype:
        return status, json.loads(payload or b"null")
    return status, payload


def check(name, condition, detail=""):
    global passed
    if condition:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed.append(name)
        print(f"  FAIL  {name}  {detail}")


def expect(name, status, body, want_status):
    check(name, status == want_status, f"-> HTTP {status}: {body}")


def staff(body):
    return {**body, "employee_details": STAFF}


def ref():
    return "TEST-" + uuid.uuid4().hex[:12]


def rows(body):
    """Read endpoints return {"1": {...}, "2": {...}}; give the rows in order."""
    return [body[k] for k in sorted(body, key=int)] if isinstance(body, dict) else []


def new_member():
    nid = str(random.randint(10_000_000, 99_999_999))
    s, b = call("/create-member", staff({
        "national_id": nid, "email_address": f"test{nid}@example.com", "phone_number": f"2547{nid}",
        "first_name": "Test", "middle_name": "Api", "surname": "Member"}))
    assert s == 200, f"create-member failed: {s} {b}"
    return b


def account(member_no, account_no):
    s, b = call("/get-accounts", {"member_no": member_no})
    return next(r for r in rows(b) if r["account_no"] == account_no)


def balance(member_no, account_no):
    return Decimal(str(account(member_no, account_no)["available_balance"]))


def wait_for_loan(member_no, loan_account_no, timeout=30):
    deadline = time.time() + timeout
    while time.time() < deadline:
        s, b = call("/get-loans", {"member_no": member_no})
        loan = next((r for r in rows(b) if r["loan_account_no"] == loan_account_no), None)
        if loan and loan["loan_status"] != "PENDING":
            return loan
        time.sleep(1)
    return None


def main():
    print(f"Testing {BASE_URL} as staff {STAFF}\n")

    print("Request validation / access control")
    s, b = call("/get-accounts", {})
    expect("missing member_no -> 400", s, b, 400)
    s, b = call("/get-accounts", None, raw=b"{not json")
    expect("malformed JSON -> 400", s, b, 400)
    s, b = call("/get-accounts", {"member_no": "abc"})
    expect("non-numeric member_no -> 400", s, b, 400)
    s, b = call("/get-accounts", {"member_no": 99999999})
    expect("unknown member -> 403", s, b, 403)
    s, b = call("/create-member", {"employee_details": {"employee_no": 1, "employee_role": "NOBODY"}})
    expect("unknown staff role -> 403", s, b, 403)

    print("\nMembers")
    m1 = new_member()
    check("create-member returns member_no and default accounts",
          all(k in m1 for k in ("member_no", "savings_account_no", "shares_account_no")), m1)
    mno, sav, sha = m1["member_no"], m1["savings_account_no"], m1["shares_account_no"]
    s, b = call("/create-member", {"member_no": mno, "national_id": "1"})
    expect("member cannot call staff-only create-member -> 403", s, b, 403)
    s, b = call("/get-member-details", {"member_no": mno})
    check("get-member-details", s == 200 and rows(b) and rows(b)[0]["member_no"] == mno, b)
    details = rows(b)[0]
    s, b = call("/create-member", staff({
        "national_id": details["national_id"], "email_address": "other" + details["email_address"],
        "phone_number": "254799999999", "first_name": "Dup", "surname": "Member"}))
    expect("duplicate national_id -> 409", s, b, 409)
    s, b = call("/create-member", staff({
        "national_id": "12345678", "email_address": "x@example.com", "phone_number": "0712345678",
        "first_name": "Bad", "surname": "Phone"}))
    expect("invalid phone -> 400", s, b, 400)
    s, b = call("/create-member", staff({"first_name": "Missing"}))
    expect("missing fields -> 400", s, b, 400)

    print("\nAccounts")
    s, b = call("/create-member-account", staff({"member_no": mno, "account_code": "FD"}))
    check("create fixed deposit account", s == 200 and b.get("account_no", "").startswith("FD-"), b)
    s, b = call("/create-member-account", staff({"member_no": mno, "account_code": "LN"}))
    expect("cannot open a loan account directly -> 400", s, b, 400)
    s, b = call("/create-member-account", staff({"member_no": 99999999, "account_code": "SA"}))
    expect("account for unknown member -> 404", s, b, 404)
    s, b = call("/get-accounts", {"member_no": mno})
    check("get-accounts lists savings, shares, fixed deposit", s == 200 and len(rows(b)) == 3, b)

    print("\nDeposits")
    r1 = ref()
    s, b = call("/deposit", {"member_no": mno, "account_no": sav, "amount": "5000.50", "transaction_reference": r1})
    check("deposit to savings updates balance", s == 200 and balance(mno, sav) == Decimal("5000.50"), b)
    s, b = call("/deposit", {"member_no": mno, "account_no": sav, "amount": 100, "transaction_reference": r1})
    expect("duplicate transaction_reference -> 409", s, b, 409)
    check("duplicate did not change balance", balance(mno, sav) == Decimal("5000.50"))
    for bad in ("-5", "0", "1.234", "abc"):
        s, b = call("/deposit", {"member_no": mno, "account_no": sav, "amount": bad, "transaction_reference": ref()})
        expect(f"invalid amount {bad!r} -> 400", s, b, 400)
    s, b = call("/deposit", staff({"member_no": mno, "account_no": sha, "amount": 20000, "transaction_reference": ref()}))
    check("teller deposit to shares", s == 200 and balance(mno, sha) == Decimal("20000.00"), b)

    m2 = new_member()
    s, b = call("/deposit", {"member_no": m2["member_no"], "account_no": sav, "amount": 10, "transaction_reference": ref()})
    expect("deposit to another member's account -> 404", s, b, 404)

    print("\nStatement")
    s, b = call("/get-account-statement", {"member_no": mno, "account_no": sav})
    check("statement is a PDF", s == 200 and isinstance(b, bytes) and b.startswith(b"%PDF"), str(b)[:200])
    s, b = call("/get-account-statement", {"member_no": mno, "account_no": sav, "as_of_date": "2020/01/01"})
    check("statement as of a past date", s == 200 and isinstance(b, bytes) and b.startswith(b"%PDF"), str(b)[:200])
    s, b = call("/get-account-statement", {"member_no": mno, "account_no": sav, "as_of_date": "01-01-2020"})
    expect("bad statement date -> 400", s, b, 400)
    s, b = call("/get-account-statement", {"member_no": m2["member_no"], "account_no": sav})
    expect("statement of another member's account -> 404", s, b, 404)

    print("\nLoan application and disbursement")
    s, b = call("/loan-application", {"member_no": mno, "product_id": "BLN", "loan_amount": 50000, "loan_term_in_months": 13})
    expect("term over product maximum -> 400", s, b, 400)
    s, b = call("/loan-application", {"member_no": mno, "product_id": "NOPE", "loan_amount": 50000, "loan_term_in_months": 12})
    expect("unknown product -> 404", s, b, 404)
    s, b = call("/loan-application", {"member_no": mno, "product_id": "BLN", "loan_amount": 50000, "loan_term_in_months": 12})
    check("apply for loan -> PENDING", s == 200 and b.get("loan_status") == "PENDING", b)
    loan_no = b.get("loan_account_no")
    s, b = call("/loan-application", {"member_no": mno, "product_id": "BLN", "loan_amount": 30000, "loan_term_in_months": 6})
    expect("second open loan -> 409", s, b, 409)
    loan = wait_for_loan(mno, loan_no)
    check("loan approved and disbursed by the job", loan is not None and loan["loan_status"] == "ACTIVE", loan)
    check("disbursed amount is the requested 50000 (limit 3 x 20000 shares)",
          loan and Decimal(str(loan["loan_amount"])) == Decimal("50000.00"), loan)
    check("savings credited with the disbursement", balance(mno, sav) == Decimal("55000.50"))
    check("loan account shows the receivable", balance(mno, loan_no) == Decimal("50000.00"))

    s, b = call("/get-loan-schedule", {"member_no": mno, "loan_account_no": loan_no})
    sched = rows(b)
    check("schedule has 12 installments", s == 200 and len(sched) == 12, b)
    check("schedule principal sums to the loan",
          sum(Decimal(str(r["principal_amount"])) for r in sched) == Decimal("50000.00"))
    s, b = call("/get-loan-schedule", {"member_no": m2["member_no"], "loan_account_no": loan_no})
    expect("another member's loan schedule -> 404", s, b, 404)

    m3 = new_member()
    s, b = call("/loan-application", {"member_no": m3["member_no"], "product_id": "BLN", "loan_amount": 50000, "loan_term_in_months": 12})
    loan3 = wait_for_loan(m3["member_no"], b.get("loan_account_no"))
    check("member without share capital is REJECTED", loan3 is not None and loan3["loan_status"] == "REJECTED", loan3)

    print("\nRepayments")
    first = sched[0]
    first_interest, first_principal = Decimal(str(first["interest_amount"])), Decimal(str(first["principal_amount"]))
    s, b = call("/loan-repayment", {"member_no": mno, "account_no": loan_no, "amount": 300, "transaction_reference": ref()})
    check("small cash repayment goes to interest first",
          s == 200 and Decimal(str(b["interest_paid"])) == Decimal("300.00") and Decimal(str(b["principal_paid"])) == 0, b)
    s, b = call("/loan-repayment", {"member_no": mno, "account_no": loan_no, "amount": 10000, "transaction_reference": ref()})
    principal_paid = Decimal(str(b.get("principal_paid", 0)))
    check("cash repayment splits interest/principal and reduces loan balance",
          s == 200 and Decimal(str(b["loan_balance"])) == Decimal("50000.00") - principal_paid
          and Decimal(str(b["interest_paid"])) + principal_paid == Decimal("10000.00"), b)
    check("first installment PAID", rows(call("/get-loan-schedule", {"member_no": mno, "loan_account_no": loan_no})[1])[0]["status"] == "PAID")
    check("loan account balance matches loans.loan_balance", balance(mno, loan_no) == Decimal(str(b["loan_balance"])))

    savings_before = balance(mno, sav)
    s, b = call("/loan-repayment", {"member_no": mno, "account_no": loan_no, "amount": 2000, "source_account": sav, "transaction_reference": ref()})
    check("repayment from own savings debits savings", s == 200 and balance(mno, sav) == savings_before - Decimal("2000.00"), b)
    s, b = call("/loan-repayment", {"member_no": mno, "account_no": loan_no, "amount": 9999999, "source_account": sav, "transaction_reference": ref()})
    expect("repayment beyond savings balance -> 422", s, b, 422)
    check("failed repayment changed nothing", balance(mno, sav) == savings_before - Decimal("2000.00"))
    s, b = call("/loan-repayment", {"member_no": mno, "account_no": loan_no, "amount": 100, "source_account": sha, "transaction_reference": ref()})
    expect("repayment from shares account -> 400", s, b, 400)
    s, b = call("/loan-repayment", {"member_no": m2["member_no"], "account_no": loan_no, "amount": 100, "transaction_reference": ref()})
    expect("repaying another member's loan -> 404", s, b, 404)

    print("\nEarly settlement")
    s, quote = call("/get-early-settlement", {"member_no": mno, "account_no": loan_no})
    check("settlement quote", s == 200 and "early_settlement_total_amount" in quote, quote)
    total = Decimal(str(quote["early_settlement_total_amount"]))
    check("quote includes outstanding principal",
          total >= Decimal(str(quote["outstanding_principal"])) and Decimal(str(quote["outstanding_principal"])) == balance(mno, loan_no), quote)
    s, b = call("/early-settlement", {"member_no": mno, "account_no": loan_no, "settlement_amount": str(total + 1), "transaction_reference": ref()})
    expect("settlement with wrong amount -> 422", s, b, 422)
    s, b = call("/early-settlement", {"member_no": mno, "account_no": loan_no, "settlement_amount": str(total), "transaction_reference": ref()})
    check("early settlement closes the loan", s == 200 and b.get("loan_status") == "CLOSED", b)
    check("loan account balance is zero", balance(mno, loan_no) == 0)
    sched = rows(call("/get-loan-schedule", {"member_no": mno, "loan_account_no": loan_no})[1])
    check("all installments PAID", all(r["status"] == "PAID" for r in sched))
    s, b = call("/loan-repayment", {"member_no": mno, "account_no": loan_no, "amount": 100, "transaction_reference": ref()})
    expect("repaying a closed loan -> 422", s, b, 422)
    s, b = call("/get-early-settlement", {"member_no": mno, "account_no": loan_no})
    expect("quote on a closed loan -> 422", s, b, 422)

    print(f"\n{passed} passed, {len(failed)} failed")
    for name in failed:
        print(f"  - {name}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
