package org.egov.digitaldoorplate.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.egov.digitaldoorplate.repository.DdpDashboardRepository.Scope;
import org.egov.digitaldoorplate.repository.DdpOperationsRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Shapes the state level garbage collection, billing and collector attendance
 * charts. Without a ULB in the scope the rows are per ULB; with a ULB they are
 * per ward (per collector for attendance), which is the drill-down.
 */
@Service
public class DdpOperationsService {

	@Autowired
	private DdpOperationsRepository repository;

	/** Garbage ids collected, against all ids, ids visited and houses allotted. */
	public Map<String, Object> collectionStatus(Scope scope, long from, long to) {
		Map<String, Number> allotted = new HashMap<>();
		for (Map<String, Object> r : repository.allotted(scope)) {
			allotted.put(String.valueOf(r.get("key")), (Number) r.get("allotted"));
		}
		List<Map<String, Object>> rows = new ArrayList<>();
		long total = 0;
		long visited = 0;
		long collected = 0;
		long allottedTotal = 0;
		for (Map<String, Object> r : repository.collection(scope, from, to)) {
			String key = String.valueOf(r.get("key"));
			long t = num(r.get("totalIds"));
			long v = num(r.get("visited"));
			long c = num(r.get("collected"));
			long a = allotted.containsKey(key) ? allotted.get(key).longValue() : 0;
			rows.add(collectionRow(key, t, v, c, a));
			total += t;
			visited += v;
			collected += c;
			allottedTotal += a;
		}
		Map<String, Object> out = level(scope, "WARD", "ULB");
		out.put("rows", rows);
		out.put("totals", collectionRow("Total", total, visited, collected, allottedTotal));
		return out;
	}

	private Map<String, Object> collectionRow(String key, long total, long visited, long collected, long allotted) {
		Map<String, Object> row = new LinkedHashMap<>();
		row.put("key", key);
		row.put("totalIds", total);
		row.put("visited", visited);
		row.put("collected", collected);
		row.put("allotted", allotted);
		row.put("percentOfTotal", percent(collected, total));
		row.put("percentOfVisited", percent(collected, visited));
		// houses are only allotted to collectors through the ward mapping, so no figure means no mapping
		row.put("percentOfAllotted", allotted > 0 ? percent(collected, allotted) : null);
		return row;
	}

	/** Amount and number of bills collected, against the bills generated in the period. */
	public Map<String, Object> billingStatus(Scope scope, long from, long to) {
		List<Map<String, Object>> rows = new ArrayList<>();
		long bills = 0;
		long paid = 0;
		BigDecimal billed = BigDecimal.ZERO;
		BigDecimal collected = BigDecimal.ZERO;
		for (Map<String, Object> r : repository.billing(scope, from, to)) {
			long b = num(r.get("bills"));
			long p = num(r.get("paidBills"));
			BigDecimal amount = money(r.get("billed"));
			BigDecimal got = money(r.get("collected"));
			rows.add(billingRow(String.valueOf(r.get("key")), b, p, amount, got));
			bills += b;
			paid += p;
			billed = billed.add(amount);
			collected = collected.add(got);
		}
		Map<String, Object> out = level(scope, "WARD", "ULB");
		out.put("rows", rows);
		out.put("totals", billingRow("Total", bills, paid, billed, collected));
		return out;
	}

	private Map<String, Object> billingRow(String key, long bills, long paidBills, BigDecimal billed,
			BigDecimal collected) {
		Map<String, Object> row = new LinkedHashMap<>();
		row.put("key", key);
		row.put("bills", bills);
		row.put("paidBills", paidBills);
		row.put("billed", billed);
		row.put("collected", collected);
		row.put("amountPercent", billed.signum() > 0 ? collected.multiply(BigDecimal.valueOf(100))
				.divide(billed, 1, RoundingMode.HALF_UP).doubleValue() : 0d);
		row.put("billPercent", percent(paidBills, bills));
		return row;
	}

	/** Collectors on duty: per ULB, or per collector of one ULB. */
	public Map<String, Object> attendance(Scope scope, long from, long to, String timezone) {
		long days = calendarDays(from, to, timezone);
		boolean ulbLevel = !StringUtils.hasText(scope.getTenantId());
		List<Map<String, Object>> rows = new ArrayList<>();
		long registered = 0;
		long dutyDays = 0;
		long today = 0;
		if (ulbLevel) {
			for (Map<String, Object> r : repository.attendanceByUlb(scope, from, to, timezone)) {
				long reg = num(r.get("registered"));
				long duty = num(r.get("dutyDays"));
				Map<String, Object> row = new LinkedHashMap<>();
				row.put("key", r.get("key"));
				row.put("registered", reg);
				row.put("presentCollectors", num(r.get("presentCollectors")));
				row.put("dutyDays", duty);
				row.put("onDutyToday", num(r.get("onDutyToday")));
				row.put("attendancePercent", percent(duty, reg * days));
				rows.add(row);
				registered += reg;
				dutyDays += duty;
				today += num(r.get("onDutyToday"));
			}
		} else {
			for (Map<String, Object> r : repository.attendanceCollectors(scope, from, to, timezone)) {
				long duty = num(r.get("dutyDays"));
				Map<String, Object> row = new LinkedHashMap<>(r);
				row.put("attendancePercent", percent(duty, days));
				rows.add(row);
				registered++;
				dutyDays += duty;
				today += Boolean.TRUE.equals(r.get("onDutyToday")) ? 1 : 0;
			}
		}
		Map<String, Object> totals = new LinkedHashMap<>();
		totals.put("registered", registered);
		totals.put("dutyDays", dutyDays);
		totals.put("onDutyToday", today);
		totals.put("attendancePercent", percent(dutyDays, registered * days));
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("level", ulbLevel ? "ULB" : "COLLECTOR");
		out.put("days", days);
		out.put("rows", rows);
		out.put("totals", totals);
		return out;
	}

	/** Collectors on duty on each day of the period. */
	public Map<String, Object> attendanceTrend(Scope scope, long from, long to, String timezone) {
		ZoneId zone = ZoneId.of(timezone);
		LocalDate start = java.time.Instant.ofEpochMilli(from).atZone(zone).toLocalDate();
		LocalDate end = java.time.Instant.ofEpochMilli(to).atZone(zone).toLocalDate();
		List<String> days = new ArrayList<>();
		for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
			days.add(d.toString());
		}
		long[] present = new long[days.size()];
		for (Map<String, Object> r : repository.attendanceTrend(scope, from, to, timezone)) {
			int idx = days.indexOf(String.valueOf(r.get("day")));
			if (idx >= 0) {
				present[idx] = num(r.get("present"));
			}
		}
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("days", days);
		out.put("present", present);
		out.put("registered", repository.registeredCollectors(scope, from, to, timezone));
		return out;
	}

	private static Map<String, Object> level(Scope scope, String withUlb, String withoutUlb) {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("level", StringUtils.hasText(scope.getTenantId()) ? withUlb : withoutUlb);
		return out;
	}

	private static long calendarDays(long from, long to, String timezone) {
		ZoneId zone = ZoneId.of(timezone);
		return java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(from).atZone(zone).toLocalDate(),
				java.time.Instant.ofEpochMilli(to).atZone(zone).toLocalDate()) + 1;
	}

	private static long num(Object value) {
		return value == null ? 0 : ((Number) value).longValue();
	}

	private static BigDecimal money(Object value) {
		return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
	}

	/** one decimal, never above 100: a count can exceed its base only when the base is stale. */
	private static double percent(long part, long whole) {
		if (whole <= 0) {
			return 0d;
		}
		return Math.min(100d, BigDecimal.valueOf(part * 100d / whole).setScale(1, RoundingMode.HALF_UP).doubleValue());
	}
}
