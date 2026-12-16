Tôi sẽ dùng bạn để phân tích bài toán, đánh giá các phương án và tạo prompt cho coding agent.
Khi gen prompt thì viết đủ chi tiết để agent có thể thực hiện trực tiếp, có yêu cầu, phạm vi công việc, cách kiểm tra kết quả và những việc không được làm.
Nếu tôi bỏ sót vấn đề gì thì bổ sung hoặc phản biện giúp tôi. Những quyết định quan trọng chưa thống nhất thì hỏi lại tôi trước, không tự quyết định thay tôi.

## Meta-prompt 1
Đọc kỹ đề bài này giúp tôi. Tôi định dùng Java nhưng chưa muốn code ngay vì cần khảo sát dataset trước, xem có bao nhiêu records, bao nhiêu campaign, kiểu dữ liệu thế nào để chọn cách xử lý phù hợp.
Tôi định chia task thành 4 bước:
- Phân tích đề, khảo sát dataset và design.
- Implement, test, verify kết quả và benchmark.
- Review độc lập ở session khác.
- Fix các vấn đề còn lại và chuẩn bị submission.
Bạn xem flow này còn thiếu gì so với đề bài không.
Gen cho tôi prompt đầu tiên để đưa vào Codex. Yêu cầu phân tích các phương án, ưu nhược điểm, độ phức tạp dựa trên dataset thực tế để tôi đánh giá và chọn solution. Cần làm rõ cả những trường hợp đề chưa quy định và cách kiểm chứng kết quả sau này.
Chưa implement ở bước này.


# Prompt 1 — Requirement Analysis & Solution Design

Tôi đang thực hiện Flinters Vietnam Software Engineer Challenge — Ad Performance Aggregator.

Hãy đóng vai trò senior software engineer và technical pair programmer. Mục tiêu là xây dựng solution chính xác, đơn giản, maintainable, memory-efficient, có performance tốt và reproducible trên dataset khoảng 1 GB.

Ưu tiên Java 21 và Maven nếu phù hợp.

### 1. Requirements & Dataset Analysis

- Đọc original challenge README, submission instructions và relevant files.
- Trích xuất functional/non-functional requirements, constraints, mandatory deliverables và acceptance criteria.
- Phân biệt explicit requirements, assumptions và optional improvements.
- Khảo sát dataset bằng phương pháp memory-efficient: schema, size, record count, campaign cardinality, numeric ranges, precision và data quality.
- Làm rõ aggregation formulas, ranking rules, zero denominators, rounding, ties và invalid input.
- Phân biệt sampled observations với full-dataset evidence.

### 2. Solution Design

Đề xuất architecture, processing flow, algorithm, project structure và error-handling policy.

So sánh các alternatives có ý nghĩa:

- Streaming vs loading all records.
- HashMap vs disk-based aggregation.
- Full sort vs bounded heap.
- BigDecimal vs double vs scaled integers.
- Single-thread vs parallel processing.
- Standard APIs vs external libraries.

Với mỗi quyết định quan trọng, giải thích evidence, trade-offs, time/space complexity và recommendation.

Đặc biệt đảm bảo:

- Metrics được tính từ aggregated totals.
- Ranking chính xác trước rounding.
- Numeric precision, overflow safety và deterministic output.
- Memory complexity được đánh giá theo campaign cardinality.
- Không tự bổ sung business rules thiếu căn cứ.

### 3. Validation Plan

Đề xuất requirement-based tests, independent correctness verification và reproducible benchmarking.

### 4. Human Decision Checkpoint

Trình bày 3–5 quyết định kỹ thuật quan trọng nhất, alternatives, recommendations và assumptions cần tôi xác nhận.

Giải thích dễ hiểu để tôi có thể đánh giá và bảo vệ các lựa chọn.

### Constraints

- Ưu tiên correctness, simplicity và maintainability.
- Không over-engineer hoặc premature optimization.
- Không invent dataset characteristics, requirements hoặc measured results.
- Báo cáo rõ những gì chưa xác minh được.
- Lưu actual prompts nguyên văn theo yêu cầu PROMPTS.md.
- Không thay đổi Git state, commit, push hoặc submit.

Dừng trước implementation để tôi review và approve solution design.


## Meta-prompt 2
Đây là kết quả sau khi chạy prompt 1 trên Codex.
Tôi thấy hướng giải quyết này khá hợp lý. Gần 27 triệu records mà chỉ có 50 campaign thì dùng streaming và HashMap là đủ rồi. Cũng không cần dùng heap vì chỉ sort 50 campaign sau khi aggregate.
Tôi đồng ý với các lựa chọn về tech stack, cách tính metric và xử lý các edge case trong report. Cứ làm single thread trước, benchmark xem kết quả thế nào rồi mới tính đến tối ưu.
Riêng phần output tôi muốn cho phép chạy lại mà không cần xóa file cũ, nhưng cần đảm bảo xử lý an toàn nếu lỗi trong quá trình ghi file.
Bạn xem các quyết định trên còn vấn đề gì không. Nếu ổn thì gen prompt 2 cho tôi để Codex implement. Phần test cần bám sát đề bài, có script Python kiểm chứng kết quả độc lập và benchmark trên dataset gốc. Cần đo cả thời gian và RAM thực tế, lưu lại cách chạy để có thể reproduce.
Chưa cần tối ưu gì thêm nếu không có lý do. Sau khi làm xong thì report lại kết quả và những phần code quan trọng để tôi review.


# Prompt 2 — Human Decisions & Implementation

Tôi đã review requirements, dataset analysis và proposed solution.

Tôi xác nhận các quyết định kỹ thuật sau:

1. Java 21, Maven Wrapper, Apache Commons CSV và single-thread streaming.
2. HashMap aggregation vì dataset có gần 27 triệu records nhưng chỉ 50 unique campaigns.
3. Full sort thay vì bounded heap vì sorting chỉ thực hiện trên aggregated campaigns, không phải toàn bộ records.
4. Checked long counters, BigDecimal spend, exact ratio comparison và output-only rounding để đảm bảo numeric correctness.
5. Fail-fast với invalid input; deterministic ranking và undefined metrics theo agreed assumptions.

Tôi ưu tiên correctness và simplicity hơn optimization chưa có measured justification.

### Implementation

Implement theo approved design và original requirements.

Đảm bảo CLI, CSV parsing, validation, resource management, contextual error messages và non-zero exit codes.

Sử dụng temporary files và safe output replacement, cho phép rerun nhưng không ghi đè input hoặc báo thành công khi output chưa hoàn chỉnh. Document actual guarantees và limitations.

### Testing & Independent Verification

- Xây dựng requirement-based tests với independently calculated expected results.
- Cover aggregation, ranking, Top 10/11 boundary, ties, rounding, zero denominators, overflow, malformed CSV và CLI failures.
- Tạo independent reference verifier bằng Python, không reuse Java production logic.
- Kiểm chứng cả hai output files: membership, ordering, totals và formatting.
- Lưu reproducible scripts, commands và verification evidence.

### Benchmark

Benchmark trên original uncompressed dataset.

Ghi lại execution commands, file size, record count, throughput, execution time, individual runs, median, JVM configuration, actual OS-level memory metric và runtime environment.

Phân biệt configured heap limit với actual memory usage, startup/JIT với OS cache effects.

Giữ baseline single-thread và BigDecimal. Chỉ đề xuất optimization dựa trên measured bottlenecks.

### Constraints

- Không thay đổi approved architecture hoặc business behavior nếu chưa có sự đồng ý của tôi.
- Tự xử lý các implementation details nhỏ.
- Không silently skip invalid records.
- Không bịa test, verification hoặc benchmark results.
- Không sửa Git index bất thường, reset, clean hoặc delete unrelated files.
- Không commit, push hoặc submit.
- Lưu raw prompts và phân biệt AI recommendations với human-approved decisions.

### Final Handoff

Báo cáo:

- Implementation và processing flow.
- Important classes/methods, complexity và trade-offs.
- Requirement coverage và actual validation evidence.
- Test, independent verification và benchmark results.
- Changed files, remaining risks và limitations.
- Những phần quan trọng tôi cần hiểu để bảo vệ solution trong interview.


## Meta-prompt 3
Đây là kết quả sau khi implement, test và benchmark.
Tôi muốn review lại ở một session mới vì cả code và test đều do AI viết, có thể cùng hiểu sai yêu cầu của đề.
Cho agent đọc đề gốc trước rồi mới review code. Tôi muốn check kỹ cách tính metric, ranking trước khi làm tròn, trường hợp hạng 10 và 11, dữ liệu lỗi và nếu chương trình lỗi giữa lúc ghi 2 file output thì sao.
Check cả performance, cách đo benchmark, script Python có thực sự kiểm chứng độc lập không và các file cần nộp đã đầy đủ chưa. Không chỉ đọc report cũ mà cần tự kiểm tra lại những phần quan trọng.
Bạn xem còn vấn đề gì đáng review nữa thì bổ sung rồi gen prompt 3 cho tôi.
Tôi muốn biết lỗi nằm ở đâu, ảnh hưởng thế nào, có evidence gì và nên sửa ra sao. Phân biệt lỗi thực sự với những cải tiến không bắt buộc.
Chỉ review, chưa sửa code.


# Prompt 3 — Independent Technical Review

Hãy đóng vai trò independent senior software engineer và technical assessment reviewer cho Flinters Software Engineer Challenge — Ad Performance Aggregator.

Mục tiêu là đánh giá solution hiện tại theo original requirements, phát hiện defects và risks có ý nghĩa, đồng thời bảo toàn những phần implementation đang hoạt động tốt.

Đây là review-only task. Không sửa source code, tests, documentation, prompts hoặc Git metadata.

### 1. Independent Requirement Analysis

Đọc original challenge README và submission instructions trước khi đọc implementation.

Tự xác định requirements, acceptance criteria, formulas, ranking rules, constraints và mandatory deliverables.

Không sử dụng project README hoặc kết luận của AI trước đó làm nguồn xác định business correctness.

### 2. Technical Review

Đối chiếu implementation, tests, reference verifier, benchmark evidence và documentation với original requirements.

Tập trung vào:

- **Correctness:** aggregation, weighted metrics, numeric precision, overflow, exact ranking, Top 10/11 boundary, ties, zero denominators và rounding.
- **CSV & failure safety:** schema, parsing, invalid input, path safety, resource cleanup, exit codes, temporary files và output replacement failures.
- **Performance:** streaming, retained memory, algorithm complexity, campaign cardinality, allocations và scalability boundaries.
- **Code quality:** readability, maintainability, separation of responsibilities và unnecessary complexity.
- **Testing:** independently derived expected results, meaningful edge cases và shared-assumption risks.
- **Verification:** reference independence, dataset identity, both output files, reproducibility và evidence reliability.
- **Benchmark:** dataset/JAR identity, commands, timing methodology, throughput, memory metrics và unsupported claims.
- **Submission:** mandatory deliverables, README accuracy, raw PROMPTS.md, portability, repository contents và Git state.

### 3. Independent Validation

Không coi existing tests pass hoặc existing reports là bằng chứng đầy đủ.

Thực hiện focused independent checks và rerun critical tests khi cần.

Có thể tái sử dụng expensive full-dataset verification hoặc benchmark evidence nếu đã xác minh được reliability và identity.

Sử dụng temporary workspace khi cần; không thay đổi existing submission files.

### 4. Review Report

Cung cấp:

- Executive summary và submission readiness.
- Requirement coverage: Requirement | Evidence | Status | Remaining risk.
- Prioritized findings: Severity | Location | Evidence | Impact | Minimal correction | Regression test.
- Testing, verification và benchmark assessment.
- Architecture, performance và code quality assessment.
- Actual commands, observed results và review limitations.

Phân loại recommendations thành Must fix, Should fix và Optional/Defer.

### Constraints

- Phân biệt confirmed defects, suspected risks, assumptions và personal preferences.
- Không tạo findings nếu không có technical justification.
- Không đề xuất optimization hoặc refactoring chỉ vì theoretical benefits.
- Không invent evidence, employer scoring rubric hoặc guarantee assessment outcome.
- Không claim validation đã thực hiện nếu chưa thực hiện.
- Không sửa code, Git state, commit, push hoặc submit.

Dừng sau review report để tôi đánh giá findings và quyết định những thay đổi cần thực hiện.


## Meta-prompt 4
Đây là kết quả review.
F1 thì tôi nghĩ tạo repo mới để nộp sẽ đơn giản hơn là cố sửa Git index của repo cũ.
F2 bổ sung các prompt đã dùng vào PROMPTS.md.
F3 thì thêm test cho trường hợp hạng 10 và 11 có metric khác nhau nhưng làm tròn lại giống nhau. Còn case lỗi khi ghi file output thứ 2, nếu đã kiểm chứng được rồi thì ghi rõ limitation là được, không cần sửa code chỉ để thêm test.
Tôi muốn giữ nguyên solution hiện tại, chưa thấy lý do cần tối ưu thêm. Nếu chỉ sửa test và docs thì cũng không cần chạy lại benchmark file 1GB, nhưng check xem số liệu cũ còn dùng được không.
Bạn xem hướng xử lý trên có vấn đề gì không rồi gen prompt cuối cho Codex. Cần kiểm tra lại build, test, output, README và các file cần nộp theo đề bài.
Dockerfile thì thêm nếu chạy thử được, không cần CI.
Nếu phát hiện lỗi mới thì báo tôi trước khi sửa. Cuối cùng chỉ ra những phần code quan trọng để tôi tự review. Chưa commit hay push nhé.


# Prompt 4 — Final Resolution & Submission Preparation

Tôi đã review independent technical review report đính kèm.

Tôi xác nhận các quyết định sau:

- F01 — Accept: Tạo clean submission repository riêng, không thay đổi original workspace.
- F02 — Accept: Hoàn thiện PROMPTS.md từ actual raw prompt history.
- F03 — Partial accept: Bổ sung focused Top 10/11 rounding regression test. Giữ existing evidence cho second-output-replacement failure nếu automation gây unnecessary complexity.
- Architecture & performance — No change: Giữ verified implementation vì chưa có evidence cần optimization hoặc refactoring thêm.

Hãy thực hiện các approved changes và:

1. Chuẩn bị repository sạch, đầy đủ mandatory deliverables theo original challenge README. Loại bỏ datasets lớn, secrets, caches và unrelated files.
2. Chạy final build, tests và CLI verification trên clean submission directory.
3. Tái sử dụng existing verification và benchmark evidence nếu source, build configuration, dependencies và output checksums không thay đổi, đồng thời các điều kiện liên quan vẫn tương đương. Nếu JAR hash khác, xác minh nguyên nhân trước khi quyết định rerun.
4. Hoàn thiện concise English README với reproducible commands, technical decisions, actual benchmark results và limitations.
5. Bổ sung Dockerfile đơn giản nếu có thể build và verify execution. Không cần CI.
6. Kiểm tra PROMPTS.md giữ nguyên actual prompts, không tái tạo hoặc làm đẹp lịch sử.

Báo cáo resolution của từng finding, changed files, actual validation results, requirement coverage, remaining risks và Git submission readiness.

Tóm tắt processing flow, key methods và technical trade-offs để tôi có thể review và bảo vệ solution trong interview.

Nếu phát hiện confirmed defect mới, báo cáo trước khi thay đổi production code.

Không invent evidence, over-engineer hoặc tự ý commit, push, publish hay submit.

Dừng khi không còn confirmed defects hoặc submission blockers.
