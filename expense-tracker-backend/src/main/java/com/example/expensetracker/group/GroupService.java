package com.example.expensetracker.group;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.common.BadRequestException;
import com.example.expensetracker.common.ConflictException;
import com.example.expensetracker.common.NotFoundException;
import com.example.expensetracker.group.GroupDtos.*;

import lombok.RequiredArgsConstructor;

/**
 * Shared expenses. Every method first proves the caller is a member of the group;
 * for anyone else the group simply doesn't exist (404), so ids can't be probed.
 */
@Service
@RequiredArgsConstructor
public class GroupService {
	private final GroupRepository groups;
	private final GroupMemberRepository members;
	private final GroupExpenseRepository expenses;
	private final SettlementRepository settlements;
	private final GroupActivityRepository activity;

	private static final SecureRandom RANDOM = new SecureRandom();
	// No 0/O, 1/I/L: invite codes are read aloud and typed on phones.
	private static final char[] CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();

	// ------------------------------------------------------------------ groups

	@Transactional
	public GroupDetail create(User user, String name) {
		ExpenseGroup g = new ExpenseGroup();
		g.setName(name.trim());
		g.setCreatedBy(user);
		g.setInviteCode(newInviteCode());
		groups.save(g);
		GroupMember me = new GroupMember();
		me.setGroup(g);
		me.setUser(user);
		me.setName(user.getName());
		members.save(me);
		log(g, user.getName(), "created the group");
		return detail(user, g.getId());
	}

	@Transactional(readOnly = true)
	public List<GroupSummary> list(User user) {
		List<GroupSummary> out = new ArrayList<>();
		for (GroupMember m : members.findMembershipsOf(user.getId())) {
			Map<Long, Long> bal = balances(m.getGroup().getId());
			out.add(new GroupSummary(m.getGroup().getId(), m.getGroup().getName(),
					members.findByGroupIdOrderById(m.getGroup().getId()).size(), bal.getOrDefault(m.getId(), 0L)));
		}
		return out;
	}

	@Transactional(readOnly = true)
	public GroupDetail detail(User user, Long groupId) {
		GroupMember me = membership(user, groupId);
		List<GroupMember> people = members.findByGroupIdOrderById(groupId);
		Map<Long, String> names = people.stream().collect(Collectors.toMap(GroupMember::getId, GroupMember::getName));
		Map<Long, Long> bal = balances(groupId);

		List<MemberView> memberViews = people.stream().map(p -> new MemberView(p.getId(), p.getName(),
				p.getId().equals(me.getId()), p.getUser() == null, bal.getOrDefault(p.getId(), 0L))).toList();
		List<TransferView> suggestions = SettleUp.minimal(bal).stream()
				.map(t -> new TransferView(t.from(), names.get(t.from()), t.to(), names.get(t.to()), t.paise())).toList();
		int greedy = SettleUp.greedy(bal).size();

		List<ExpenseView> expenseViews = expenses.findTop100ByGroupIdOrderBySpentOnDescIdDesc(groupId).stream()
				.map(GroupService::view).toList();
		List<SettlementView> settlementViews = settlements.findTop50ByGroupIdOrderByIdDesc(groupId).stream()
				.map(s -> new SettlementView(s.getId(), s.getFrom().getId(), s.getFrom().getName(), s.getTo().getId(),
						s.getTo().getName(), s.getAmountPaise(), s.getCreatedAt()))
				.toList();
		List<ActivityView> log = activity.findTop30ByGroupIdOrderByIdDesc(groupId).stream()
				.map(a -> new ActivityView(a.getActor(), a.getMessage(), a.getAt())).toList();

		ExpenseGroup g = me.getGroup();
		return new GroupDetail(g.getId(), g.getName(), g.getInviteCode(), me.getId(), expenses.totalSpent(groupId),
				memberViews, suggestions, greedy, expenseViews, settlementViews, log);
	}

	/** Joins with an invite code. Joining twice is harmless: you get the group back. */
	@Transactional
	public GroupDetail join(User user, String code) {
		ExpenseGroup g = groups.findByInviteCode(code.trim().toUpperCase())
				.orElseThrow(() -> new NotFoundException("No group with that invite code"));
		if (members.findByGroupIdAndUserId(g.getId(), user.getId()).isEmpty()) {
			if (members.existsByGroupIdAndNameIgnoreCase(g.getId(), user.getName())) {
				throw new ConflictException("Someone called %s is already in this group".formatted(user.getName()));
			}
			GroupMember m = new GroupMember();
			m.setGroup(g);
			m.setUser(user);
			m.setName(user.getName());
			members.save(m);
			log(g, user.getName(), "joined with the invite code");
		}
		return detail(user, g.getId());
	}

	/** Adds someone without an account (a guest). */
	@Transactional
	public GroupDetail addGuest(User user, Long groupId, String name) {
		GroupMember me = membership(user, groupId);
		String n = name.trim();
		if (members.existsByGroupIdAndNameIgnoreCase(groupId, n)) {
			throw new ConflictException("%s is already in this group".formatted(n));
		}
		GroupMember m = new GroupMember();
		m.setGroup(me.getGroup());
		m.setName(n);
		try {
			members.saveAndFlush(m);
		} catch (DataIntegrityViolationException e) { // two people adding the same name at once
			throw new ConflictException("%s is already in this group".formatted(n));
		}
		log(me.getGroup(), me.getName(), "added " + n);
		return detail(user, groupId);
	}

	// ------------------------------------------------------------------ expenses

	@Transactional
	public GroupDetail addExpense(User user, Long groupId, ExpenseRequest req) {
		GroupMember me = membership(user, groupId);
		GroupExpense e = new GroupExpense();
		e.setGroup(me.getGroup());
		fill(e, groupId, req);
		expenses.save(e);
		log(me.getGroup(), me.getName(), "added “%s” (%s)".formatted(e.getTitle(), rupees(e.getAmountPaise())));
		return detail(user, groupId);
	}

	/**
	 * Edits an expense. `version` must match what the editor loaded; if someone else saved
	 * in between, this is refused instead of silently overwriting their change.
	 */
	@Transactional
	public GroupDetail updateExpense(User user, Long groupId, Long expenseId, ExpenseRequest req) {
		GroupMember me = membership(user, groupId);
		GroupExpense e = expenses.findByIdAndGroupId(expenseId, groupId)
				.orElseThrow(() -> new NotFoundException("Expense not found"));
		if (req.version() == null) {
			throw new BadRequestException("version is required when editing");
		}
		if (req.version() != e.getVersion()) {
			throw new ConflictException("Someone else changed this expense while you were editing. Reload to see their version.");
		}
		fill(e, groupId, req);
		try {
			expenses.saveAndFlush(e); // @Version check happens here for truly simultaneous saves
		} catch (ObjectOptimisticLockingFailureException ex) {
			throw new ConflictException("Someone else changed this expense while you were editing. Reload to see their version.");
		}
		log(me.getGroup(), me.getName(), "edited “%s”".formatted(e.getTitle()));
		return detail(user, groupId);
	}

	@Transactional
	public GroupDetail deleteExpense(User user, Long groupId, Long expenseId) {
		GroupMember me = membership(user, groupId);
		GroupExpense e = expenses.findByIdAndGroupId(expenseId, groupId)
				.orElseThrow(() -> new NotFoundException("Expense not found"));
		expenses.delete(e);
		log(me.getGroup(), me.getName(), "deleted “%s” (%s)".formatted(e.getTitle(), rupees(e.getAmountPaise())));
		return detail(user, groupId);
	}

	private void fill(GroupExpense e, Long groupId, ExpenseRequest req) {
		Map<Long, GroupMember> byId = members.findByGroupIdOrderById(groupId).stream()
				.collect(Collectors.toMap(GroupMember::getId, Function.identity()));
		GroupMember payer = byId.get(req.paidBy());
		if (payer == null) {
			throw new BadRequestException("The payer isn't in this group");
		}
		List<Long> people = new ArrayList<>();
		Map<Long, Long> values = new HashMap<>();
		for (ShareInput s : req.shares()) {
			if (!byId.containsKey(s.memberId())) {
				throw new BadRequestException("Someone in the split isn't in this group");
			}
			people.add(s.memberId());
			values.put(s.memberId(), s.value() == null ? 0L : s.value());
		}
		Map<Long, Long> split;
		try {
			split = Splitter.split(req.amountPaise(), people, req.splitType(), values);
		} catch (Splitter.InvalidSplit ex) {
			throw new BadRequestException(ex.getMessage());
		}

		e.setTitle(req.title().trim());
		e.setAmountPaise(req.amountPaise());
		e.setPaidBy(payer);
		e.setSplitType(req.splitType());
		e.setSpentOn(req.date());
		// Update shares in place. Clearing and re-adding would make Hibernate insert the
		// new rows before deleting the old ones (its flush order), breaking the unique
		// (expense, member) key for anyone who stays in the split.
		e.getShares().removeIf(s -> !split.containsKey(s.getMember().getId()));
		Map<Long, ExpenseShare> existing = e.getShares().stream()
				.collect(Collectors.toMap(s -> s.getMember().getId(), Function.identity()));
		split.forEach((memberId, paise) -> {
			ExpenseShare s = existing.get(memberId);
			if (s == null) {
				s = new ExpenseShare();
				s.setExpense(e);
				s.setMember(byId.get(memberId));
				e.getShares().add(s);
			}
			s.setSharePaise(paise);
			s.setInputValue(req.splitType() == Splitter.Type.EQUAL ? 1 : values.get(memberId));
		});
	}

	// ------------------------------------------------------------------ settling up

	@Transactional
	public GroupDetail settle(User user, Long groupId, SettlementRequest req) {
		GroupMember me = membership(user, groupId);
		if (Objects.equals(req.from(), req.to())) {
			throw new BadRequestException("Choose two different people");
		}
		GroupMember from = members.findByIdAndGroupId(req.from(), groupId)
				.orElseThrow(() -> new BadRequestException("The payer isn't in this group"));
		GroupMember to = members.findByIdAndGroupId(req.to(), groupId)
				.orElseThrow(() -> new BadRequestException("The receiver isn't in this group"));
		Settlement s = new Settlement();
		s.setGroup(me.getGroup());
		s.setFrom(from);
		s.setTo(to);
		s.setAmountPaise(req.amountPaise());
		settlements.save(s);
		log(me.getGroup(), me.getName(), "recorded %s paying %s %s".formatted(from.getName(), to.getName(), rupees(req.amountPaise())));
		return detail(user, groupId);
	}

	/**
	 * Net balance per member in paise: paid − owed + settlements sent − settlements received.
	 * Positive means the group owes them. Always sums to zero.
	 */
	Map<Long, Long> balances(Long groupId) {
		Map<Long, Long> bal = new LinkedHashMap<>();
		members.findByGroupIdOrderById(groupId).forEach(m -> bal.put(m.getId(), 0L));
		expenses.paidByMember(groupId).forEach(r -> bal.merge(r.getMemberId(), r.getAmount(), Long::sum));
		expenses.owedByMember(groupId).forEach(r -> bal.merge(r.getMemberId(), -r.getAmount(), Long::sum));
		settlements.sentByMember(groupId).forEach(r -> bal.merge(r.getMemberId(), r.getAmount(), Long::sum));
		settlements.receivedByMember(groupId).forEach(r -> bal.merge(r.getMemberId(), -r.getAmount(), Long::sum));
		return bal;
	}

	// ------------------------------------------------------------------ demo

	/**
	 * A ready-made "Goa trip" with four guests, so a visitor can see splitting and
	 * settling without inviting real friends. The numbers are chosen so the optimal
	 * settle-up needs 3 payments where the usual greedy method needs 4.
	 */
	@Transactional
	public GroupDetail demo(User user) {
		GroupDetail created = create(user, "Goa trip (demo)");
		Long gid = created.id();
		Long you = created.you();
		Map<String, Long> m = new LinkedHashMap<>();
		m.put("You", you);
		for (String guest : List.of("Aarav", "Diya", "Kabir", "Meera")) {
			GroupMember g = new GroupMember();
			g.setGroup(groups.getReferenceById(gid));
			g.setName(guest);
			members.save(g);
			m.put(guest, g.getId());
		}
		LocalDate d = LocalDate.now().minusDays(9);
		record Item(String title, long rupees, String payer, Splitter.Type type, Map<String, Long> values, int day) {
		}
		Map<String, Long> eq4 = ordered("You", 1, "Diya", 1, "Kabir", 1, "Meera", 1);
		List<Item> items = List.of(
				new Item("Villa, 3 nights", 22_300, "You", Splitter.Type.EQUAL, eq4, 0),
				new Item("Scooter rentals", 2_400, "Aarav", Splitter.Type.SHARES, ordered("You", 2, "Aarav", 1, "Diya", 1), 0),
				new Item("Seafood dinner at Britto's", 6_200, "Kabir", Splitter.Type.EQUAL,
						ordered("You", 1, "Aarav", 1, "Diya", 1, "Kabir", 1, "Meera", 1), 1),
				new Item("Parasailing", 7_100, "Kabir", Splitter.Type.SHARES, ordered("You", 2, "Kabir", 1, "Meera", 1), 1),
				new Item("Groceries for the villa", 1_800, "Kabir", Splitter.Type.EXACT,
						ordered("You", 36_000, "Aarav", 36_000, "Diya", 36_000, "Kabir", 36_000, "Meera", 36_000), 2),
				new Item("Cab from the airport", 2_100, "Aarav", Splitter.Type.SHARES,
						ordered("You", 2, "Aarav", 1, "Diya", 2, "Kabir", 2, "Meera", 1), 0),
				new Item("Club entry", 3_100, "Kabir", Splitter.Type.PERCENT,
						ordered("You", 2_500, "Diya", 2_500, "Kabir", 2_500, "Meera", 2_500), 2));
		for (Item it : items) {
			List<ShareInput> shares = it.values().entrySet().stream()
					.map(e -> new ShareInput(m.get(e.getKey()), e.getValue())).toList();
			addExpense(user, gid, new ExpenseRequest(it.title(), it.rupees() * 100, m.get(it.payer()), it.type(),
					d.plusDays(it.day()), shares, null));
		}
		return detail(user, gid);
	}

	private static Map<String, Long> ordered(Object... kv) {
		Map<String, Long> out = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) {
			out.put((String) kv[i], ((Number) kv[i + 1]).longValue());
		}
		return out;
	}

	// ------------------------------------------------------------------ helpers

	private GroupMember membership(User user, Long groupId) {
		return members.findByGroupIdAndUserId(groupId, user.getId())
				.orElseThrow(() -> new NotFoundException("Group not found"));
	}

	private String newInviteCode() {
		for (int attempt = 0; attempt < 5; attempt++) {
			char[] c = new char[8];
			for (int i = 0; i < c.length; i++) {
				c[i] = CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)];
			}
			String code = new String(c);
			if (!groups.existsByInviteCode(code)) {
				return code;
			}
		}
		throw new IllegalStateException("Couldn't generate a unique invite code");
	}

	private void log(ExpenseGroup g, String actor, String message) {
		activity.save(new GroupActivity(g, actor, message));
	}

	private static ExpenseView view(GroupExpense e) {
		return new ExpenseView(e.getId(), e.getTitle(), e.getAmountPaise(), e.getPaidBy().getId(), e.getPaidBy().getName(),
				e.getSplitType(), e.getSpentOn(), e.getVersion(),
				e.getShares().stream().map(s -> new ShareView(s.getMember().getId(), s.getMember().getName(),
						s.getSharePaise(), s.getInputValue())).toList());
	}

	static String rupees(long paise) {
		return "₹" + Splitter.rupees(paise);
	}
}
