import Foundation

public enum IraqiEduClientError: Error, LocalizedError {
    case invalidUrl
    case serverError(statusCode: Int, message: String)
    case offlineOrUnreachable(Error)

    public var errorDescription: String? {
        switch self {
        case .invalidUrl: return "رابط الخادم غير صالح."
        case .serverError(let code, let msg): return "خطأ من الخادم (\(code)): \(msg)"
        case .offlineOrUnreachable: return "تعذر الاتصال بالخادم، يرجى التحقق من الإنترنت."
        }
    }
}

public final class IraqiEduApiClient: @unchecked Sendable {
    private let baseURL: URL
    private let session: URLSession
    private var bearerToken: String?

    public init(baseURLString: String, session: URLSession = .shared) throws {
        guard let url = URL(string: baseURLString) else {
            throw IraqiEduClientError.invalidUrl
        }
        self.baseURL = url
        self.session = session
    }

    public func setToken(_ token: String?) {
        self.bearerToken = token
    }

    public func login(phone: String, password: String) async throws -> StudentAuthResponse {
        let payload = StudentAuthRequest(
            fullNameAr: nil,
            phone: phone,
            password: password,
            governorate: nil,
            stageCode: nil,
            gradeCode: nil,
            branchCode: nil
        )
        let response: StudentAuthResponse = try await request(path: "/api/v1/auth/login", method: "POST", body: payload)
        self.bearerToken = response.token
        return response
    }

    public func fetchLeaderboard(
        scope: LeaderboardScope,
        gradeCode: String? = nil,
        branchCode: String? = nil,
        subjectCode: String? = nil,
        governorate: String? = nil
    ) async throws -> LeaderboardResponse {
        var components = URLComponents(url: baseURL.appendingPathComponent("api/v1/leaderboard"), resolvingAgainstBaseURL: false)
        var queryItems = [URLQueryItem(name: "scope", value: scope.rawValue)]
        if let g = gradeCode { queryItems.append(URLQueryItem(name: "grade_code", value: g)) }
        if let b = branchCode { queryItems.append(URLQueryItem(name: "branch_code", value: b)) }
        if let s = subjectCode { queryItems.append(URLQueryItem(name: "subject_code", value: s)) }
        if let gov = governorate { queryItems.append(URLQueryItem(name: "governorate", value: gov)) }
        components?.queryItems = queryItems
        guard let url = components?.url else { throw IraqiEduClientError.invalidUrl }
        return try await execute(url: url, method: "GET", bodyData: nil)
    }

    public func syncQuizResult(_ payload: QuizSyncRequest) async throws -> QuizSyncResponse {
        try await request(path: "/api/v1/quizzes/sync", method: "POST", body: payload)
    }

    private func request<T: Encodable, R: Decodable>(path: String, method: String, body: T?) async throws -> R {
        let url = baseURL.appendingPathComponent(path.trimmingCharacters(in: CharacterSet(charactersIn: "/")))
        let bodyData = try body.map { try JSONEncoder().encode($0) }
        return try await execute(url: url, method: method, bodyData: bodyData)
    }

    private func execute<R: Decodable>(url: URL, method: String, bodyData: Data?) async throws -> R {
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token = bearerToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = bodyData

        let (data, response): (Data, URLResponse)
        do {
            (data, response) = try await session.data(for: req)
        } catch {
            throw IraqiEduClientError.offlineOrUnreachable(error)
        }

        if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw IraqiEduClientError.serverError(statusCode: http.statusCode, message: text)
        }

        return try JSONDecoder().decode(R.self, from: data)
    }
}
