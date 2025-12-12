import { Routes, Route, Navigate } from 'react-router-dom';
import Layout from './components/Layout';
import { ToastContainer } from './components/Toast';
import Dashboard from './pages/Dashboard';
import CohortList from './pages/CohortList';
import CohortDetail from './pages/CohortDetail';
import CreateCohort from './pages/CreateCohort';
import MembershipQuery from './pages/MembershipQuery';
import SimulatorInfo from './pages/SimulatorInfo';

function App() {
  return (
    <>
      <Layout>
        <Routes>
          <Route path="/" element={<Dashboard />} />
          <Route path="/cohorts" element={<CohortList />} />
          <Route path="/cohorts/new" element={<CreateCohort />} />
          <Route path="/cohorts/:id" element={<CohortDetail />} />
          <Route path="/membership" element={<MembershipQuery />} />
          <Route path="/simulator" element={<SimulatorInfo />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </Layout>
      <ToastContainer />
    </>
  );
}

export default App;

