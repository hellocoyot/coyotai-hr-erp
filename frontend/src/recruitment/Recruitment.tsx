import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api } from "../api";
import { ErrorState, Loading } from "../components";
import type { PeopleProps } from "../people/types";
import { RecruitmentConfiguration } from "./RecruitmentConfiguration";
import { ManpowerRequests, JobOpenings } from "./Manpower";
import { Candidates, Applications } from "./Candidates";
import { Interviews } from "./Interviews";
import { Assessments } from "./Assessments";
import { Selections } from "./Selections";
import { Offers } from "./Offers";
import { endpoint } from "./shared";
import "./recruitment.css";
type Props = PeopleProps & {
  mode:
    | "offers"
    | "dashboard"
    | "configuration"
    | "requisitions"
    | "jobs"
    | "candidates"
    | "applications"
    | "interviews"
    | "assessments"
    | "selections";
};
export default function Recruitment(props: Props) {
  switch (props.mode) {
    case "offers":
      return <Offers {...props} />;
    case "selections":
      return <Selections {...props} />;
    case "assessments":
      return <Assessments {...props} />;
    case "interviews":
      return <Interviews {...props} />;
    case "configuration":
      return <RecruitmentConfiguration {...props} />;
    case "requisitions":
      return <ManpowerRequests {...props} />;
    case "jobs":
      return <JobOpenings {...props} />;
    case "candidates":
      return <Candidates {...props} />;
    case "applications":
      return <Applications {...props} />;
    default:
      return <Dashboard {...props} />;
  }
}
function Dashboard({ tenantId }: PeopleProps) {
  const q = useQuery({
    queryKey: ["recruitment-dashboard", tenantId],
    queryFn: () =>
      api<{
        openPositions: number;
        pendingRequisitions: number;
        candidates: number;
        applications: number;
        pipeline: { stage_code: string; stage_kind: string; count: number }[];
      }>(`${endpoint(tenantId)}/dashboard`),
  });
  return (
    <>
      <div className="eyebrow">RECRUITMENT OVERVIEW</div>
      <h1>Hiring workspace</h1>
      <p className="intro">
        Live staffing capacity and application stages within your authorized
        scope.
      </p>
      {q.isPending ? (
        <Loading />
      ) : q.error ? (
        <ErrorState error={q.error} />
      ) : (
        <>
          <div className="metric-grid">
            {[
              ["Open positions", q.data.openPositions],
              ["Pending manpower approvals", q.data.pendingRequisitions],
              ["Candidates", q.data.candidates],
              ["Applications", q.data.applications],
            ].map(([label, amount]) => (
              <article className="metric" key={label}>
                <span>{label}</span>
                <strong>{amount}</strong>
              </article>
            ))}
          </div>
          <section className="panel">
            <h2>Application stages</h2>
            {q.data.pipeline.length ? (
              <div className="table-scroll">
                <table>
                  <thead>
                    <tr>
                      <th>Stage code</th>
                      <th>Stage type</th>
                      <th>Applications</th>
                    </tr>
                  </thead>
                  <tbody>
                    {q.data.pipeline.map((p) => (
                      <tr key={`${p.stage_code}:${p.stage_kind}`}>
                        <td>{p.stage_code}</td>
                        <td>{p.stage_kind}</td>
                        <td>{p.count}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <p>No applications have been registered.</p>
            )}
          </section>
          <div className="button-row">
            <Link to="/recruitment/requisitions">Manpower requests</Link>
            <Link to="/recruitment/jobs">Job openings</Link>
            <Link to="/recruitment/candidates">Candidates</Link>
            <Link to="/recruitment/applications">Pipeline</Link>
          </div>
        </>
      )}
    </>
  );
}
